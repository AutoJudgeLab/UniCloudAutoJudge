package org.university.judge.api.submission.application;

import java.util.List;
import java.util.UUID;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Fixed-window counters in Redis, checked before the multipart upload is handed to the service.
 *
 * <p>Redis is not on the durable acceptance path: by default an unavailable Redis lets submissions
 * through (fail-open), so a Redis outage near a deadline does not turn into rejected work. Set
 * {@code submission.rate-limit.fail-closed=true} to reject instead when abuse is the bigger risk.
 */
@Component
@EnableConfigurationProperties(SubmissionRateLimitSettings.class)
public class SubmissionRateLimiter {

    private static final Logger LOG = LoggerFactory.getLogger(SubmissionRateLimiter.class);

    /** Returns 0 when allowed, otherwise the seconds until the busiest window resets. */
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>("""
            local window = tonumber(ARGV[1])
            local wait = 0
            for i, key in ipairs(KEYS) do
                local count = redis.call('INCR', key)
                if count == 1 or redis.call('TTL', key) < 0 then
                    redis.call('EXPIRE', key, window)
                end
                if count > tonumber(ARGV[i + 1]) then
                    wait = math.max(wait, redis.call('TTL', key), 1)
                end
            end
            return wait
            """, Long.class);

    private final StringRedisTemplate redis;
    private final SubmissionRateLimitSettings settings;
    private final MeterRegistry meters;

    public SubmissionRateLimiter(StringRedisTemplate redis, SubmissionRateLimitSettings settings, MeterRegistry meters) {
        this.redis = redis;
        this.settings = settings;
        this.meters = meters;
    }

    public void check(UUID studentId, String remoteAddress) {
        if (!settings.enabled()) return;
        Long wait;
        try {
            List<String> keys = settings.perAddress() > 0
                    ? List.of("rate-limit:submission:student:" + studentId, "rate-limit:submission:ip:" + remoteAddress)
                    : List.of("rate-limit:submission:student:" + studentId);
            wait = redis.execute(SCRIPT, keys, String.valueOf(settings.window().toSeconds()),
                    String.valueOf(settings.perStudent()), String.valueOf(settings.perAddress()));
        } catch (RuntimeException unavailable) {
            wait = null;
        }
        if (wait == null) {
            meters.counter("judge.submissions.rate_limit", "outcome", "unavailable").increment();
            if (settings.failClosed()) throw new SubmissionRateLimitException(settings.window().toSeconds());
            LOG.atWarn().addKeyValue("reason", "REDIS_UNAVAILABLE").log("Submission rate limit skipped (fail-open)");
            return;
        }
        if (wait > 0) {
            meters.counter("judge.submissions.rate_limit", "outcome", "rejected").increment();
            throw new SubmissionRateLimitException(wait);
        }
    }
}
