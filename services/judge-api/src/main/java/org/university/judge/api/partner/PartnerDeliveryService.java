package org.university.judge.api.partner;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Sends completed evaluations to partner modules without ever blocking acceptance or grading.
 *
 * <p>Flow: (1) {@link #enqueue} records one durable row per (partner, completed submission);
 * (2) {@link #deliverNext} locks one due row, posts it and records the outcome in the same
 * transaction. While a partner is down its circuit is open, rows stay due and are sent after it
 * recovers. Duplicates are prevented by the unique key here and by {@code Idempotency-Key} at the
 * receiver; a crash between the HTTP 2xx and the commit re-sends the same key, which the receiver
 * must treat as a replay.
 */
public class PartnerDeliveryService {

    private static final Logger LOG = LoggerFactory.getLogger(PartnerDeliveryService.class);
    static final String GRADE_EVENT = "judge.grade.recorded.v1";
    static final String ANALYTICS_EVENT = "judge.submission.evaluated.v1";

    private final JdbcTemplate jdbc;
    private final PartnerProperties properties;
    private final PartnerHttpClient client;
    private final ObjectMapper mapper;
    private final MeterRegistry meters;
    private final Map<String, CircuitBreaker> breakers = new ConcurrentHashMap<>();
    private final Map<String, Double> pending = new ConcurrentHashMap<>();

    public PartnerDeliveryService(JdbcTemplate jdbc, PartnerProperties properties, PartnerHttpClient client,
            ObjectMapper mapper, MeterRegistry meters, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.client = client;
        this.mapper = mapper;
        this.meters = meters;
        properties.endpoints().forEach((name, endpoint) -> {
            if (!endpoint.enabled()) return;
            var breaker = new CircuitBreaker(properties.circuitFailureThreshold(), properties.circuitOpenDuration(), clock);
            breakers.put(name, breaker);
            pending.put(name, Double.NaN);
            Gauge.builder("judge.partner.circuit.open", breaker, b -> b.state() == CircuitBreaker.State.CLOSED ? 0 : 1)
                    .tag("partner", name).register(meters);
            Gauge.builder("judge.partner.deliveries.pending", pending, p -> p.getOrDefault(name, Double.NaN))
                    .tag("partner", name).register(meters);
        });
    }

    public Map<String, CircuitBreaker> breakers() {
        return breakers;
    }

    /** Adds rows for newly completed submissions. Idempotent; safe to run from several API replicas. */
    @Transactional(timeout = 15)
    public int enqueue(String partner, PartnerProperties.Endpoint endpoint) {
        String identityFilter = endpoint.kind() == PartnerProperties.Kind.GRADE ? "AND u.external_issuer IS NOT NULL" : "";
        return jdbc.update("""
                INSERT INTO partner_deliveries (id, partner, submission_id, created_at, next_attempt_at)
                SELECT gen_random_uuid(), ?, s.id, clock_timestamp(), clock_timestamp()
                FROM submissions s
                JOIN submission_results r ON r.submission_id = s.id
                JOIN users u ON u.id = s.student_id
                WHERE s.status = 'COMPLETED' AND s.completed_at >= ? %s
                  AND NOT EXISTS (SELECT 1 FROM partner_deliveries d WHERE d.partner = ? AND d.submission_id = s.id)
                ORDER BY s.completed_at, s.id
                LIMIT 500
                ON CONFLICT (partner, submission_id) DO NOTHING
                """.formatted(identityFilter), partner, Timestamp.from(properties.sendCompletedFrom()), partner);
    }

    /** Returns false when nothing was due or the circuit is open. */
    @Transactional(timeout = 15)
    public boolean deliverNext(String partner, PartnerProperties.Endpoint endpoint) {
        CircuitBreaker breaker = breakers.get(partner);
        if (breaker == null || !breaker.tryAcquire()) return false;
        try {
            return deliverLocked(partner, endpoint, breaker);
        } catch (RuntimeException databaseOrMapping) {
            // No HTTP call was classified; do not leave a HALF_OPEN probe permit dangling.
            breaker.release();
            throw databaseOrMapping;
        }
    }

    private boolean deliverLocked(String partner, PartnerProperties.Endpoint endpoint, CircuitBreaker breaker) {
        var rows = jdbc.queryForList("""
                SELECT d.id, d.attempt_count, s.id AS submission_id, s.assignment_id, s.assignment_revision_id,
                    s.programming_language, s.submitted_at, s.completed_at, s.attempt_count AS evaluation_attempts,
                    r.total_score, r.maximum_score, r.passed_tests, r.total_tests, r.execution_time_ms, r.verdict,
                    u.id AS student_id, u.username, u.external_issuer, u.external_subject
                FROM partner_deliveries d
                JOIN submissions s ON s.id = d.submission_id
                JOIN submission_results r ON r.submission_id = s.id
                JOIN users u ON u.id = s.student_id
                WHERE d.partner = ? AND d.delivered_at IS NULL AND d.abandoned_at IS NULL
                  AND d.next_attempt_at <= clock_timestamp()
                ORDER BY d.next_attempt_at, d.created_at, d.id
                LIMIT 1
                FOR UPDATE OF d SKIP LOCKED
                """, partner);
        if (rows.isEmpty()) {
            breaker.release();
            return false;
        }
        var row = rows.getFirst();
        UUID id = (UUID) row.get("id");
        int attempts = ((Number) row.get("attempt_count")).intValue();
        String eventType = endpoint.kind() == PartnerProperties.Kind.GRADE ? GRADE_EVENT : ANALYTICS_EVENT;
        String json = mapper.writeValueAsString(payload(id, eventType, endpoint.kind(), row));

        long started = System.nanoTime();
        var result = client.post(endpoint, id, eventType, json);
        meters.timer("judge.partner.request", "partner", partner, "outcome", result.outcome().name())
                .record(java.time.Duration.ofNanos(System.nanoTime() - started));
        meters.counter("judge.partner.deliveries", "partner", partner, "outcome", result.outcome().name()).increment();

        switch (result.outcome()) {
            case DELIVERED -> {
                breaker.onSuccess();
                jdbc.update("""
                        UPDATE partner_deliveries SET delivered_at = clock_timestamp(), last_status = ?, last_error_code = ?,
                            attempt_count = LEAST(attempt_count::bigint + 1, 2147483647)::int WHERE id = ?
                        """, result.status(), result.errorCode(), id);
            }
            case REJECTED -> {
                // The partner answered, so it is healthy; the payload itself is the problem.
                breaker.onSuccess();
                abandon(id, result);
                LOG.atError().addKeyValue("partner", partner).addKeyValue("deliveryId", id)
                        .addKeyValue("status", (long) result.status()).log("Partner rejected delivery; abandoned");
            }
            case RETRY, AUTH_FAILURE -> {
                breaker.onFailure();
                if (attempts + 1 >= properties.maxAttempts()) {
                    abandon(id, result);
                    LOG.atError().addKeyValue("partner", partner).addKeyValue("deliveryId", id)
                            .log("Partner delivery abandoned after max attempts; replay with infrastructure/operations/replay-partner-deliveries.sql");
                } else {
                    jdbc.update("""
                            UPDATE partner_deliveries SET attempt_count = LEAST(attempt_count::bigint + 1, 2147483647)::int,
                                last_status = ?, last_error_code = ?, next_attempt_at = clock_timestamp() + (? * interval '1 second')
                            WHERE id = ?
                            """, result.status(), result.errorCode(), properties.retrySeconds(attempts), id);
                    LOG.atWarn().addKeyValue("partner", partner).addKeyValue("deliveryId", id)
                            .addKeyValue("reason", result.errorCode()).log("Partner delivery deferred");
                }
            }
        }
        return true;
    }

    /** Refreshes the pending-delivery gauges. */
    public void refreshMetrics() {
        for (String partner : breakers.keySet()) {
            try {
                Long count = jdbc.queryForObject("""
                        SELECT count(*) FROM partner_deliveries WHERE partner = ? AND delivered_at IS NULL AND abandoned_at IS NULL
                        """, Long.class, partner);
                pending.put(partner, count == null ? Double.NaN : count.doubleValue());
            } catch (RuntimeException unavailable) {
                pending.put(partner, Double.NaN);
            }
        }
    }

    private void abandon(UUID id, PartnerHttpClient.Result result) {
        jdbc.update("""
                UPDATE partner_deliveries SET abandoned_at = clock_timestamp(), last_status = ?, last_error_code = ?,
                    attempt_count = LEAST(attempt_count::bigint + 1, 2147483647)::int WHERE id = ?
                """, result.status(), result.errorCode(), id);
    }

    static Map<String, Object> payload(UUID deliveryId, String eventType, PartnerProperties.Kind kind, Map<String, Object> row) {
        var body = new LinkedHashMap<String, Object>();
        body.put("eventId", deliveryId.toString());
        body.put("eventType", eventType);
        body.put("source", "unicloud-judge");
        body.put("submissionId", row.get("submission_id").toString());
        body.put("assignmentId", row.get("assignment_id").toString());
        body.put("assignmentRevisionId", row.get("assignment_revision_id").toString());
        var student = new LinkedHashMap<String, Object>();
        student.put("judgeUserId", row.get("student_id").toString());
        student.put("issuer", row.get("external_issuer"));
        student.put("subject", row.get("external_subject"));
        body.put("student", student);
        body.put("verdict", row.get("verdict"));
        body.put("score", decimal(row.get("total_score")));
        body.put("maximumScore", decimal(row.get("maximum_score")));
        body.put("completedAt", instant(row.get("completed_at")));
        if (kind == PartnerProperties.Kind.ANALYTICS) {
            student.put("username", row.get("username"));
            body.put("programmingLanguage", row.get("programming_language"));
            body.put("passedTests", row.get("passed_tests"));
            body.put("totalTests", row.get("total_tests"));
            body.put("executionTimeMs", row.get("execution_time_ms"));
            body.put("submittedAt", instant(row.get("submitted_at")));
            body.put("evaluationAttempts", row.get("evaluation_attempts"));
        }
        return body;
    }

    private static String decimal(Object value) {
        return value == null ? null : ((BigDecimal) value).stripTrailingZeros().toPlainString();
    }

    private static String instant(Object value) {
        if (value == null) return null;
        if (value instanceof Timestamp timestamp) return timestamp.toInstant().toString();
        if (value instanceof java.time.OffsetDateTime offset) return offset.toInstant().toString();
        if (value instanceof Instant instant) return instant.toString();
        return value.toString();
    }
}
