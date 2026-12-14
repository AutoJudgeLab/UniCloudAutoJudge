package org.university.judge.worker.observability;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics;
import io.micrometer.core.instrument.binder.system.ProcessorMetrics;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;
import org.university.judge.worker.config.ScalingProperties;
import org.university.judge.worker.config.WorkerProperties;

/**
 * Prometheus metrics of one worker: grading time, queue wait, verdicts and busy slots.
 * The numbers feed the dashboards and the FinOps report (CPU-seconds per evaluation).
 */
@Component
public class WorkerMetrics implements InitializingBean, DisposableBean {

    private static final Logger LOG = LoggerFactory.getLogger(WorkerMetrics.class);

    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final ScalingProperties scaling;
    private final AtomicInteger busy = new AtomicInteger();
    private HttpServer server;

    public WorkerMetrics(ScalingProperties scaling, WorkerProperties properties) {
        this.scaling = scaling;
        registry.config().commonTags("consumer", properties.consumerName());
        Gauge.builder("judge.worker.slots.busy", busy, AtomicInteger::get).register(registry);
        Gauge.builder("judge.worker.slots.total", properties, WorkerProperties::concurrency).register(registry);
        Gauge.builder("judge.worker.sandbox.cpus", properties, p -> p.sandbox().cpus()).register(registry);
        new JvmMemoryMetrics().bindTo(registry);
        new ProcessorMetrics().bindTo(registry);
    }

    @Override
    public void afterPropertiesSet() throws IOException {
        if (!scaling.metricsEnabled()) return;
        server = HttpServer.create(new InetSocketAddress(scaling.metricsHost(), scaling.metricsPort()), 0);
        server.createContext("/metrics", exchange -> {
            byte[] body = registry.scrape().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain; version=0.0.4; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.setExecutor(null);
        server.start();
        LOG.info("Worker metrics on http://{}:{}/metrics", scaling.metricsHost(), scaling.metricsPort());
    }

    @Override
    public void destroy() {
        if (server != null) server.stop(0);
    }

    public void evaluationStarted() {
        busy.incrementAndGet();
    }

    public void evaluationFinished() {
        busy.decrementAndGet();
    }

    /** Time from durable acceptance (event createdAt) until the worker picked the job up. */
    public void queueWait(String createdAt) {
        try {
            Duration wait = Duration.between(Instant.parse(createdAt), Instant.now());
            if (!wait.isNegative()) Timer.builder("judge.worker.queue.wait").publishPercentileHistogram().register(registry).record(wait);
        } catch (RuntimeException unparsable) {
            // Older events without createdAt are simply not measured.
        }
    }

    public void graded(String verdict, String language, Duration grading) {
        Timer.builder("judge.worker.evaluation").tag("verdict", verdict).tag("language", language)
                .publishPercentileHistogram().register(registry).record(grading);
    }

    public void disposition(String action) {
        registry.counter("judge.worker.records", "action", action).increment();
    }
}
