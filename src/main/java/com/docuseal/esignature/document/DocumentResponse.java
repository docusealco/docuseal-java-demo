package com.docuseal.esignature.document;

import com.docuseal.esignature.event.Event;
import com.docuseal.esignature.template.TemplateResponse;
import java.time.Instant;
import java.util.List;

public record DocumentResponse(
    Long id,
    SigningStatus status,
    TemplateResponse template,
    EventSummary event,
    List<SignerResponse> signers,
    Instant completedAt,
    Instant archivedAt,
    Instant createdAt) {

  public record EventSummary(Long id, String name) {}

  public record SignerResponse(
      String name,
      String email,
      String role,
      SigningStatus status,
      String signingSlug,
      Instant completedAt) {

    static SignerResponse from(Submitter submitter) {
      return new SignerResponse(
          submitter.getName(),
          submitter.getEmail(),
          submitter.getRole(),
          submitter.getStatus(),
          submitter.getSlug(),
          submitter.getCompletedAt());
    }
  }

  static DocumentResponse from(Document document) {
    return from(document, document.getTemplate().getRoles());
  }

  static DocumentResponse from(Document document, List<String> roles) {
    Submission submission = document.getSubmission();
    Event event = document.getAttendee() == null ? null : document.getAttendee().getEvent();

    return new DocumentResponse(
        document.getId(),
        document.getStatus(),
        TemplateResponse.from(document.getTemplate(), roles),
        event == null ? null : new EventSummary(event.getId(), event.getName()),
        submission == null
            ? List.of()
            : submission.getSubmitters().stream().map(SignerResponse::from).toList(),
        submission == null ? null : submission.getCompletedAt(),
        document.getArchivedAt(),
        document.getCreatedAt());
  }
}
