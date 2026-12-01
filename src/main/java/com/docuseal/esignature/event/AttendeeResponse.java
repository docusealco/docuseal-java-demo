package com.docuseal.esignature.event;

import com.docuseal.esignature.document.Document;
import com.docuseal.esignature.document.SigningStatus;
import com.docuseal.esignature.document.Submitter;
import java.time.Instant;

public record AttendeeResponse(
    Long id,
    String name,
    String email,
    SigningStatus status,
    Instant signedAt,
    String signingSlug,
    Long documentId,
    boolean documentArchived,
    Instant createdAt) {

  static AttendeeResponse from(Attendee attendee, Document document) {
    Submitter submitter = attendee.getSubmitter();

    return new AttendeeResponse(
        attendee.getId(),
        attendee.getName(),
        attendee.getEmail(),
        document == null ? submitter.getStatus() : document.getStatus(),
        submitter.getCompletedAt(),
        submitter.getSlug(),
        document == null ? null : document.getId(),
        document != null && document.isArchived(),
        attendee.getCreatedAt());
  }
}
