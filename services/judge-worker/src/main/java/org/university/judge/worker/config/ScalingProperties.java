package org.university.judge.worker.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * On-demand operation and observability of one worker process.
 *
 * @param idleShutdown   exit with status 0 after this long without queued or running work; {@code 0} keeps the
 *                       worker running forever (the old behaviour). The autoscaler starts workers again when
 *                       the stream has a backlog (infrastructure/autoscaler).
 * @param metricsEnabled expose Prometheus metrics on {@code metricsHost:metricsPort/metrics}
 * @param metricsHost    bind address; keep 127.0.0.1 or a private interface, never a public one
 */
@ConfigurationProperties("judge.worker.scaling")
public record ScalingProperties(
        @DefaultValue("0s") Duration idleShutdown,
        @DefaultValue("false") boolean metricsEnabled,
        @DefaultValue("127.0.0.1") String metricsHost,
        @DefaultValue("9464") int metricsPort) {

    public ScalingProperties {
        if (idleShutdown == null || idleShutdown.isNegative())
            throw new IllegalArgumentException("judge.worker.scaling.idle-shutdown must be zero or positive");
        if (metricsPort < 1 || metricsPort > 65535) throw new IllegalArgumentException("Invalid metrics port");
    }
}
