package com.docuseal.esignature.event;

import com.docuseal.esignature.template.Template;
import java.time.Instant;
import java.time.LocalDate;

public record EventResponse(
    Long id,
    String slug,
    String name,
    EventKind kind,
    LocalDate startsOn,
    String description,
    boolean registrationOpen,
    TemplateSummary template,
    long attendeesCount,
    long signedCount,
    Instant archivedAt,
    Instant createdAt) {

  public record TemplateSummary(Long id, String name) {}

  static EventResponse from(Event event, long attendeesCount, long signedCount, LocalDate today) {
    Template template = event.getTemplate();

    return new EventResponse(
        event.getId(),
        event.getSlug(),
        event.getName(),
        event.getKind(),
        event.getStartsOn(),
        event.getDescription(),
        event.isRegistrationOpen(today),
        template == null ? null : new TemplateSummary(template.getId(), template.getName()),
        attendeesCount,
        signedCount,
        event.getArchivedAt(),
        event.getCreatedAt());
  }
}
