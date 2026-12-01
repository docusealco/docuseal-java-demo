package com.docuseal.esignature.docuseal;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Checks the secrets of a DocuSeal webhook. Each secret that is configured must match; with none
 * configured every request is accepted.
 */
@Component
public class WebhookVerifier {

  private static final String HMAC_ALGORITHM = "HmacSHA256";
  private static final Duration TOLERANCE = Duration.ofMinutes(5);

  private final DocusealProperties properties;
  private final Clock clock;

  WebhookVerifier(DocusealProperties properties, Clock clock) {
    this.properties = properties;
    this.clock = clock;
  }

  public boolean isValid(String secretHeader, String signatureHeader, byte[] body) {
    if (StringUtils.hasText(properties.webhookSecret())
        && !secureEquals(secretHeader, properties.webhookSecret())) {
      return false;
    }
    if (StringUtils.hasText(properties.webhookHmacSecret())) {
      return isValidSignature(signatureHeader, body);
    }
    return true;
  }

  /** The header is {@code <timestamp>.<hex HMAC-SHA256 of "<timestamp>.<raw body>">}. */
  private boolean isValidSignature(String header, byte[] body) {
    String[] parts = header == null ? new String[0] : header.split("\\.", 2);
    if (parts.length != 2 || !parts[0].matches("\\d{1,15}") || parts[1].isEmpty()) {
      return false;
    }

    Instant sentAt = Instant.ofEpochSecond(Long.parseLong(parts[0]));
    if (Duration.between(sentAt, clock.instant()).abs().compareTo(TOLERANCE) > 0) {
      return false;
    }

    return secureEquals(parts[1], sign(parts[0], body));
  }

  private String sign(String timestamp, byte[] body) {
    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(
          new SecretKeySpec(
              properties.webhookHmacSecret().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
      mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(mac.doFinal(body));
    } catch (NoSuchAlgorithmException | InvalidKeyException e) {
      throw new IllegalStateException(e);
    }
  }

  private static boolean secureEquals(String actual, String expected) {
    return MessageDigest.isEqual(
        (actual == null ? "" : actual).getBytes(StandardCharsets.UTF_8),
        expected.getBytes(StandardCharsets.UTF_8));
  }
}
