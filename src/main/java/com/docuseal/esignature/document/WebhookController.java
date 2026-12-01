package com.docuseal.esignature.document;

import com.docuseal.esignature.docuseal.WebhookVerifier;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives DocuSeal webhooks. The body is bound as bytes and parsed only after the check, because
 * the signature covers exactly what DocuSeal sent. Events that match no record are accepted and
 * ignored: DocuSeal reports every submission of its account, not only the ones made here.
 */
@RestController
class WebhookController {

  @JsonNaming(SnakeCaseStrategy.class)
  record Webhook(String eventType, Data data) {}

  /**
   * @param id the signer's id for a form event, the submission's id for an expiry
   * @param externalId whatever the creator of the submission chose; this app sets a UUID
   */
  @JsonNaming(SnakeCaseStrategy.class)
  record Data(
      Long id,
      String externalId,
      Instant openedAt,
      Instant startedAt,
      Instant declinedAt,
      Instant completedAt,
      Instant expireAt,
      List<Signer> submitters) {}

  @JsonNaming(SnakeCaseStrategy.class)
  record Signer(String externalId) {}

  private final WebhookVerifier verifier;
  private final SubmissionService submissions;
  private final JsonMapper jsonMapper;
  private final Clock clock;

  WebhookController(
      WebhookVerifier verifier, SubmissionService submissions, JsonMapper jsonMapper, Clock clock) {
    this.verifier = verifier;
    this.submissions = submissions;
    this.jsonMapper = jsonMapper;
    this.clock = clock;
  }

  @PostMapping("/api/webhooks/docuseal")
  ResponseEntity<Void> receive(
      @RequestHeader(name = "X-Webhook-Secret", required = false) String secret,
      @RequestHeader(name = "X-Docuseal-Signature", required = false) String signature,
      @RequestBody(required = false) byte[] body) {
    byte[] rawBody = body == null ? new byte[0] : body;

    if (!verifier.isValid(secret, signature, rawBody)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }

    Webhook webhook;
    try {
      webhook = jsonMapper.readValue(rawBody, Webhook.class);
    } catch (JacksonException e) {
      return ResponseEntity.badRequest().build();
    }

    if (webhook != null && webhook.eventType() != null && webhook.data() != null) {
      handle(webhook.eventType(), webhook.data());
    }
    return ResponseEntity.ok().build();
  }

  private void handle(String eventType, Data data) {
    if (data.id() == null) {
      return;
    }
    switch (eventType) {
      case "form.viewed" -> record(data, SubmitterEvent.OPENED, data.openedAt());
      case "form.started" -> record(data, SubmitterEvent.STARTED, data.startedAt());
      case "form.declined" -> record(data, SubmitterEvent.DECLINED, data.declinedAt());
      case "form.completed" -> record(data, SubmitterEvent.COMPLETED, data.completedAt());
      case "submission.expired" -> {
        List<UUID> externalIds =
            Optional.ofNullable(data.submitters()).orElse(List.of()).stream()
                .flatMap(signer -> uuid(signer.externalId()).stream())
                .toList();

        submissions.expire(data.id(), externalIds, timeOrNow(data.expireAt()));
      }
      default -> {}
    }
  }

  private void record(Data data, SubmitterEvent event, Instant time) {
    uuid(data.externalId())
        .ifPresent(externalId ->
            submissions.recordSubmitterEvent(externalId, data.id(), event, timeOrNow(time)));
  }

  private Instant timeOrNow(Instant time) {
    return time == null ? clock.instant() : time;
  }

  private static Optional<UUID> uuid(String value) {
    try {
      return Optional.ofNullable(value).map(UUID::fromString);
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
