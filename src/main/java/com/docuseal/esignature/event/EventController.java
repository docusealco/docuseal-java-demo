package com.docuseal.esignature.event;

import com.docuseal.esignature.event.EventService.AttendeeList;
import com.docuseal.esignature.event.EventService.EventList;
import com.docuseal.esignature.event.EventService.EventTemplate;
import com.docuseal.esignature.security.AccountUser;
import com.docuseal.esignature.web.PdfUploads;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
class EventController {

  private final EventService events;

  EventController(EventService events) {
    this.events = events;
  }

  record EventTemplateRequest(
      @NotNull(message = "Please choose one of your templates.") Long templateId) {}

  @GetMapping
  EventList list(
      @AuthenticationPrincipal AccountUser user,
      @RequestParam(defaultValue = "false") boolean archived,
      @RequestParam(defaultValue = "1") @Positive int page) {
    return events.list(user.id(), archived, page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  EventResponse create(
      @AuthenticationPrincipal AccountUser user, @Valid @RequestBody EventRequest event) {
    return events.create(user.id(), event);
  }

  @GetMapping("/{id}")
  EventResponse get(@AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return events.get(user.id(), id);
  }

  @PatchMapping("/{id}")
  EventResponse update(
      @AuthenticationPrincipal AccountUser user,
      @PathVariable long id,
      @Valid @RequestBody EventUpdateRequest event) {
    return events.update(user.id(), id, event);
  }

  @PostMapping("/{id}/archive")
  EventResponse archive(@AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return events.archive(user.id(), id);
  }

  @GetMapping("/{id}/attendees")
  AttendeeList attendees(
      @AuthenticationPrincipal AccountUser user,
      @PathVariable long id,
      @RequestParam(defaultValue = "1") @Positive int page) {
    return events.attendees(user.id(), id, page);
  }

  @GetMapping("/{id}/template")
  EventTemplate template(@AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return events.template(user.id(), id);
  }

  @PutMapping("/{id}/template")
  EventResponse attachTemplate(
      @AuthenticationPrincipal AccountUser user,
      @PathVariable long id,
      @Valid @RequestBody EventTemplateRequest template) {
    return events.attachTemplate(user.id(), id, template.templateId());
  }

  @PostMapping("/{id}/template")
  @ResponseStatus(HttpStatus.CREATED)
  EventResponse uploadTemplate(
      @AuthenticationPrincipal AccountUser user,
      @PathVariable long id,
      @Valid @ModelAttribute PdfUploads upload) {
    return events.uploadTemplate(user.id(), id, upload.pdfFiles(), upload.name());
  }
}
