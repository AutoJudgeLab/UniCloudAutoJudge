package org.university.judge.api.partner;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Outgoing integrations with other UniCloud modules. Disabled unless {@code partners.enabled=true}.
 *
 * <p>Each endpoint is keyed by a short partner name ({@code portal-grades}, {@code analytics}).
 * Contracts (URL, payload fields, authentication) still have to be confirmed with Teams 1 and 4;
 * see docs/partner-integration.md.
 */
@ConfigurationProperties("partners")
public record PartnerProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("PT5S") Duration pollInterval,
        @DefaultValue("20") int batchSize,
        @DefaultValue("PT5S") Duration requestTimeout,
        @DefaultValue("PT5S") Duration retryInitialDelay,
        @DefaultValue("PT30M") Duration retryMaxDelay,
        @DefaultValue("50") int maxAttempts,
        @DefaultValue("5") int circuitFailureThreshold,
        @DefaultValue("PT30S") Duration circuitOpenDuration,
        /** Only submissions completed at or after this instant are sent (avoids flooding partners with history). */
        @DefaultValue("1970-01-01T00:00:00Z") Instant sendCompletedFrom,
        Map<String, Endpoint> endpoints) {

    public PartnerProperties {
        endpoints = endpoints == null ? Map.of() : Map.copyOf(endpoints);
        if (batchSize < 1 || batchSize > 500) throw new IllegalArgumentException("partners.batch-size must be 1–500");
        if (maxAttempts < 1) throw new IllegalArgumentException("partners.max-attempts must be positive");
        if (retryInitialDelay.compareTo(Duration.ofSeconds(1)) < 0 || retryMaxDelay.compareTo(retryInitialDelay) < 0)
            throw new IllegalArgumentException("partners retry delays must be ordered and at least one second");
        for (var name : endpoints.keySet()) {
            if (!name.matches("[a-z0-9-]{1,32}")) throw new IllegalArgumentException("Invalid partner name: " + name);
        }
    }

    public long retrySeconds(int previousAttempts) {
        long multiplier = 1L << Math.min(20, previousAttempts);
        return Math.min(retryMaxDelay.toSeconds(), retryInitialDelay.toSeconds() * multiplier);
    }

    /**
     * @param kind       {@code GRADE} (official grade for Team 1, Portal identities only) or {@code ANALYTICS}
     *                   (every evaluated attempt for Team 4)
     * @param token      bearer token for the partner (until Portal token exchange is available)
     * @param hmacSecret shared secret used to sign the body (X-Judge-Signature: sha256=...)
     */
    public record Endpoint(@DefaultValue("true") boolean enabled, Kind kind, URI url, String token, String hmacSecret) {
        public Endpoint {
            if (enabled) {
                if (kind == null) throw new IllegalArgumentException("partners.endpoints.*.kind is required");
                if (url == null || !("https".equals(url.getScheme()) || "http".equals(url.getScheme())))
                    throw new IllegalArgumentException("partners.endpoints.*.url must be http(s)");
            }
        }
        @Override public String toString() {
            return "Endpoint[enabled=" + enabled + ", kind=" + kind + ", url=" + url + ", token=<redacted>, hmacSecret=<redacted>]";
        }
    }

    public enum Kind { GRADE, ANALYTICS }
}
