package org.university.judge.api.observability;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Lets Prometheus scrape {@code /actuator/prometheus} with a static secret in {@code X-Metrics-Token}
 * instead of a short-lived administrator JWT. Only active when {@code observability.scrape-token} is set;
 * otherwise the existing ADMIN rule in the main security configuration applies unchanged.
 *
 * <p>The route stays blocked at the public Caddy edge (@private matcher); this token protects it on
 * the private network as well (zero trust: every caller is verified, even internal ones).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("!'${observability.scrape-token:}'.isBlank()")
public class MetricsScrapeSecurity {

    static final String HEADER = "X-Metrics-Token";

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain metricsScrapeChain(HttpSecurity http, @Value("${observability.scrape-token}") String token) throws Exception {
        byte[] expected = token.getBytes(StandardCharsets.UTF_8);
        if (expected.length < 32) throw new IllegalStateException("observability.scrape-token must have at least 32 characters");
        return http
                .securityMatcher("/actuator/prometheus")
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/actuator/prometheus").access((authentication, context) ->
                                new AuthorizationDecision(matches(expected, context.getRequest().getHeader(HEADER))))
                        .anyRequest().denyAll())
                // CSRF stays enabled: the only permitted method is GET, which CSRF protection never blocks.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .build();
    }

    static boolean matches(byte[] expected, String presented) {
        return presented != null && MessageDigest.isEqual(expected, presented.getBytes(StandardCharsets.UTF_8));
    }
}
