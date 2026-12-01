package com.docuseal.esignature.docuseal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class WebhookVerifierTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
  private static final byte[] BODY =
      "{\"event_type\":\"form.viewed\"}".getBytes(StandardCharsets.UTF_8);

  @Test
  void acceptsEverythingWhenNoSecretIsConfigured() {
    assertThat(verifier("", "").isValid(null, null, BODY)).isTrue();
  }

  @Test
  void checksTheSecretHeader() {
    WebhookVerifier verifier = verifier("secret", "");

    assertThat(verifier.isValid("secret", null, BODY)).isTrue();
    assertThat(verifier.isValid("other", null, BODY)).isFalse();
    assertThat(verifier.isValid(null, null, BODY)).isFalse();
  }

  @Test
  void checksTheSignatureOverTheTimestampAndTheRawBody() throws Exception {
    WebhookVerifier verifier = verifier("", "whsec_test");
    long now = NOW.getEpochSecond();

    assertThat(verifier.isValid(null, signature("whsec_test", now, BODY), BODY)).isTrue();
    assertThat(verifier.isValid(null, signature("whsec_other", now, BODY), BODY)).isFalse();
    assertThat(verifier.isValid(null, signature("whsec_test", now, new byte[0]), BODY)).isFalse();
    assertThat(verifier.isValid(null, null, BODY)).isFalse();
  }

  @Test
  void rejectsATimestampMoreThanFiveMinutesAway() throws Exception {
    WebhookVerifier verifier = verifier("", "whsec_test");
    long now = NOW.getEpochSecond();

    assertThat(verifier.isValid(null, signature("whsec_test", now - 600, BODY), BODY)).isFalse();
    assertThat(verifier.isValid(null, signature("whsec_test", now + 600, BODY), BODY)).isFalse();
    assertThat(verifier.isValid(null, "abc." + "0".repeat(64), BODY)).isFalse();
  }

  @Test
  void requiresEveryConfiguredSecret() throws Exception {
    WebhookVerifier verifier = verifier("secret", "whsec_test");
    String signature = signature("whsec_test", NOW.getEpochSecond(), BODY);

    assertThat(verifier.isValid("secret", signature, BODY)).isTrue();
    assertThat(verifier.isValid("secret", null, BODY)).isFalse();
    assertThat(verifier.isValid(null, signature, BODY)).isFalse();
  }

  private static WebhookVerifier verifier(String secret, String hmacSecret) {
    return new WebhookVerifier(
        new DocusealProperties("key", "user@example.com", "docuseal.com", secret, hmacSecret),
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private static String signature(String secret, long timestamp, byte[] body) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));

    return timestamp + "." + HexFormat.of().formatHex(mac.doFinal(body));
  }
}
