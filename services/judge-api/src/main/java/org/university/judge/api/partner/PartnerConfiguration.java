package org.university.judge.api.partner;

import java.time.Clock;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import tools.jackson.databind.ObjectMapper;

/** Wires partner delivery only when {@code partners.enabled=true}; otherwise nothing runs. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PartnerProperties.class)
@EnableScheduling
@ConditionalOnProperty(name = "partners.enabled", havingValue = "true")
public class PartnerConfiguration {

    @Bean
    PartnerDeliveryService partnerDeliveryService(JdbcTemplate jdbc, PartnerProperties properties, ObjectMapper mapper,
            MeterRegistry meters) {
        return new PartnerDeliveryService(jdbc, properties, new PartnerHttpClient(properties.requestTimeout()), mapper,
                meters, Clock.systemUTC());
    }

    @Bean
    PartnerDeliveryJob partnerDeliveryJob(PartnerDeliveryService service, PartnerProperties properties) {
        return new PartnerDeliveryJob(service, properties);
    }

    static class PartnerDeliveryJob {
        private final PartnerDeliveryService service;
        private final PartnerProperties properties;

        PartnerDeliveryJob(PartnerDeliveryService service, PartnerProperties properties) {
            this.service = service;
            this.properties = properties;
        }

        @Scheduled(fixedDelayString = "${partners.poll-interval:PT5S}")
        public void run() {
            properties.endpoints().forEach((name, endpoint) -> {
                if (!endpoint.enabled()) return;
                try {
                    service.enqueue(name, endpoint);
                    for (int i = 0; i < properties.batchSize(); i++) if (!service.deliverNext(name, endpoint)) break;
                } catch (RuntimeException failure) {
                    // Database hiccup: rows are durable, the next run continues. Acceptance is unaffected.
                    LoggerFactory.getLogger(PartnerDeliveryJob.class).atWarn().addKeyValue("partner", name)
                            .addKeyValue("reason", failure.getClass().getSimpleName()).log("Partner delivery batch interrupted");
                }
            });
            service.refreshMetrics();
        }
    }
}
