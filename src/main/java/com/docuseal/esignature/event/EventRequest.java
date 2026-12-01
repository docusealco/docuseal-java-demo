package com.docuseal.esignature.event;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.util.StringUtils;

public record EventRequest(
    @NotBlank(message = NAME_MESSAGE) @Size(max = 255, message = NAME_LENGTH_MESSAGE) String name,
    @NotNull(message = KIND_MESSAGE) EventKind kind,
    @NotNull(message = DATE_MESSAGE) LocalDate startsOn,
    String description) {

  static final String NAME_MESSAGE = "Please enter the event name.";
  static final String NAME_LENGTH_MESSAGE = "The event name can be up to 255 characters long.";
  static final String KIND_MESSAGE = "Please choose the event type.";
  static final String DATE_MESSAGE = "Please enter the event date.";

  public EventRequest {
    name = name == null ? null : name.strip();
    description = StringUtils.hasText(description) ? description.strip() : null;
  }
}
