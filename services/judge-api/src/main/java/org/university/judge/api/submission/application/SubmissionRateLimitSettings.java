package org.university.judge.api.submission.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Per-student and per-source-address limits for {@code POST /api/assignments/{id}/submissions}.
 *
 * <p>The limits protect the worker pool and the free-tier budget from scripted floods. They are
 * deliberately generous for a real student (an idempotent retry of the same request also counts).
 *
 * <p>{@code perAddress = 0} disables the address limit. Enable it only when the API sees real client
 * addresses (for example {@code server.forward-headers-strategy=native} behind a trusted proxy);
 * otherwise every request appears to come from the reverse proxy and one shared counter would
 * throttle the whole class during a deadline rush.
 */
@ConfigurationProperties("submission.rate-limit")
public record SubmissionRateLimitSettings(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("6") int perStudent,
        @DefaultValue("0") int perAddress,
        @DefaultValue("1m") Duration window,
        @DefaultValue("false") boolean failClosed) {

    public SubmissionRateLimitSettings {
        if (perStudent < 1 || perAddress < 0 || window == null
                || window.compareTo(Duration.ofSeconds(1)) < 0 || window.compareTo(Duration.ofHours(1)) > 0) {
            throw new IllegalArgumentException("Submission rate limits must be positive with a 1 second–1 hour window");
        }
    }
}
