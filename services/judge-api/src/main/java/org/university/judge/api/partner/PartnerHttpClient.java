package org.university.judge.api.partner;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Posts one signed JSON event. Classifies the outcome; never throws for HTTP or network failures. */
public class PartnerHttpClient {

    public enum Outcome {
        /** 2xx, or 409 meaning the receiver already has this idempotency key. */
        DELIVERED,
        /** Network error, timeout, 408, 425, 429 or 5xx: retry later and count as a circuit failure. */
        RETRY,
        /** 401/403: our credentials are wrong or expired; retry later (an operator must fix the config). */
        AUTH_FAILURE,
        /** Other 4xx: the payload is unacceptable; retrying the same bytes will not help. */
        REJECTED
    }

    public record Result(Outcome outcome, int status, String errorCode) { }

    private final HttpClient http;
    private final Duration timeout;

    public PartnerHttpClient(Duration timeout) {
        this(HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build(), timeout);
    }

    PartnerHttpClient(HttpClient http, Duration timeout) {
        this.http = http;
        this.timeout = timeout;
    }

    public Result post(PartnerProperties.Endpoint endpoint, UUID deliveryId, String eventType, String json) {
        var request = HttpRequest.newBuilder(endpoint.url())
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", deliveryId.toString())
                .header("X-Judge-Event-Type", eventType)
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        if (endpoint.token() != null && !endpoint.token().isBlank()) request.header("Authorization", "Bearer " + endpoint.token());
        if (endpoint.hmacSecret() != null && !endpoint.hmacSecret().isBlank())
            request.header("X-Judge-Signature", "sha256=" + sign(endpoint.hmacSecret(), json));
        try {
            HttpResponse<Void> response = http.send(request.build(), HttpResponse.BodyHandlers.discarding());
            return classify(response.statusCode());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return new Result(Outcome.RETRY, 0, "INTERRUPTED");
        } catch (java.net.http.HttpTimeoutException slow) {
            return new Result(Outcome.RETRY, 0, "TIMEOUT");
        } catch (IOException | RuntimeException unreachable) {
            return new Result(Outcome.RETRY, 0, "UNREACHABLE");
        }
    }

    static Result classify(int status) {
        if (status >= 200 && status < 300) return new Result(Outcome.DELIVERED, status, null);
        if (status == 409) return new Result(Outcome.DELIVERED, status, "DUPLICATE");
        if (status == 401 || status == 403) return new Result(Outcome.AUTH_FAILURE, status, "AUTH_" + status);
        if (status == 408 || status == 425 || status == 429 || status >= 500) return new Result(Outcome.RETRY, status, "HTTP_" + status);
        return new Result(Outcome.REJECTED, status, "HTTP_" + status);
    }

    /** HMAC-SHA256 of the exact request body, lower-case hex. */
    public static String sign(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HmacSHA256 unavailable", impossible);
        }
    }
}
