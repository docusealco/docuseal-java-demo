package com.docuseal.esignature.template;

import java.time.Instant;
import java.util.List;

public record TemplateResponse(
    Long id,
    String name,
    String slug,
    List<String> roles,
    boolean reusable,
    Instant archivedAt,
    Instant createdAt) {

  public static TemplateResponse from(Template template) {
    return from(template, template.getRoles());
  }

  public static TemplateResponse from(Template template, List<String> roles) {
    return new TemplateResponse(
        template.getId(),
        template.getName(),
        template.getSlug(),
        roles,
        template.isReusable(),
        template.getArchivedAt(),
        template.getCreatedAt());
  }
}
