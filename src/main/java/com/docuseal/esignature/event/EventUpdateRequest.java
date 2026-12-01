package com.docuseal.esignature.event;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import org.springframework.util.StringUtils;

/**
 * A partial update: a property that is left out of the JSON is {@code null} here and keeps its
 * value. The description can also be cleared, with {@code null} or a blank string; Jackson calls a
 * setter only for a property that is present, which is how the two cases are told apart.
 */
public class EventUpdateRequest {

  @Size(min = 1, message = EventRequest.NAME_MESSAGE)
  @Size(max = 255, message = EventRequest.NAME_LENGTH_MESSAGE)
  private String name;

  private EventKind kind;

  private LocalDate startsOn;

  private String description;

  private boolean descriptionSet;

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name == null ? null : name.strip();
  }

  public EventKind getKind() {
    return kind;
  }

  public void setKind(EventKind kind) {
    this.kind = kind;
  }

  public LocalDate getStartsOn() {
    return startsOn;
  }

  public void setStartsOn(LocalDate startsOn) {
    this.startsOn = startsOn;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = StringUtils.hasText(description) ? description.strip() : null;
    this.descriptionSet = true;
  }

  public boolean isDescriptionSet() {
    return descriptionSet;
  }
}
