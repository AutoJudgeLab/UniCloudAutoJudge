package org.university.judge.api.partner;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.university.judge.api.partner.PartnerHttpClient.Outcome;

class PartnerHttpClientTest {

    @Test
    void classifiesResponses() {
        assertThat(PartnerHttpClient.classify(200).outcome()).isEqualTo(Outcome.DELIVERED);
        assertThat(PartnerHttpClient.classify(202).outcome()).isEqualTo(Outcome.DELIVERED);
        assertThat(PartnerHttpClient.classify(409).outcome()).as("receiver already has the key").isEqualTo(Outcome.DELIVERED);
        assertThat(PartnerHttpClient.classify(401).outcome()).isEqualTo(Outcome.AUTH_FAILURE);
        assertThat(PartnerHttpClient.classify(403).outcome()).isEqualTo(Outcome.AUTH_FAILURE);
        assertThat(PartnerHttpClient.classify(429).outcome()).isEqualTo(Outcome.RETRY);
        assertThat(PartnerHttpClient.classify(503).outcome()).isEqualTo(Outcome.RETRY);
        assertThat(PartnerHttpClient.classify(400).outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(PartnerHttpClient.classify(422).outcome()).isEqualTo(Outcome.REJECTED);
    }

    @Test
    void signsBodyWithHmacSha256() {
        // RFC 4231 test case 2.
        assertThat(PartnerHttpClient.sign("Jefe", "what do ya want for nothing?"))
                .isEqualTo("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843");
    }
}
