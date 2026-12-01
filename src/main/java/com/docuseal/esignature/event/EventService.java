package com.docuseal.esignature.event;

import com.docuseal.esignature.account.AccountRepository;
import com.docuseal.esignature.document.Document;
import com.docuseal.esignature.document.DocumentRepository;
import com.docuseal.esignature.docuseal.DocusealClient.PdfFile;
import com.docuseal.esignature.event.AttendeeRepository.EventCounts;
import com.docuseal.esignature.template.Template;
import com.docuseal.esignature.template.TemplateRepository;
import com.docuseal.esignature.template.TemplateResponse;
import com.docuseal.esignature.template.TemplateService;
import com.docuseal.esignature.template.TemplateService.ArchiveCounts;
import com.docuseal.esignature.web.InvalidInputException;
import com.docuseal.esignature.web.NotFoundException;
import com.docuseal.esignature.web.Pages;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Calls DocuSeal outside the database transactions, as {@code DocumentService} describes. */
@Service
class EventService {

  private static final String PAST_DATE_MESSAGE = "The event date cannot be in the past.";
  private static final Sort BY_DATE = Sort.by("startsOn", "id");
  private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

  private final EventRepository events;
  private final AttendeeRepository attendees;
  private final DocumentRepository documents;
  private final TemplateRepository templates;
  private final AccountRepository accounts;
  private final TemplateService templateService;
  private final TransactionTemplate transaction;
  private final Clock clock;

  EventService(
      EventRepository events,
      AttendeeRepository attendees,
      DocumentRepository documents,
      TemplateRepository templates,
      AccountRepository accounts,
      TemplateService templateService,
      TransactionTemplate transaction,
      Clock clock) {
    this.events = events;
    this.attendees = attendees;
    this.documents = documents;
    this.templates = templates;
    this.accounts = accounts;
    this.templateService = templateService;
    this.transaction = transaction;
    this.clock = clock;
  }

  record EventList(List<EventResponse> data, int page, boolean hasNextPage, ArchiveCounts counts) {}

  record AttendeeList(List<AttendeeResponse> data, int page, boolean hasNextPage) {}

  record EventSummary(Long id, String name) {}

  record EventTemplate(
      TemplateResponse template, String builderToken, List<EventSummary> otherEvents) {}

  @Transactional(readOnly = true)
  EventList list(Long accountId, boolean archived, int page) {
    Pageable pageable = Pages.of(page, BY_DATE);
    Slice<Event> slice =
        archived
            ? events.findByAccountIdAndArchivedAtIsNotNull(accountId, pageable)
            : events.findByAccountIdAndArchivedAtIsNull(accountId, pageable);
    Map<Long, EventCounts> counts =
        attendees.countByEventIds(slice.map(Event::getId).getContent()).stream()
            .collect(Collectors.toMap(EventCounts::getEventId, Function.identity()));

    return new EventList(
        slice.map(event -> response(event, counts.get(event.getId()), today())).getContent(),
        page,
        slice.hasNext(),
        new ArchiveCounts(
            events.countByAccountIdAndArchivedAtIsNull(accountId),
            events.countByAccountIdAndArchivedAtIsNotNull(accountId)));
  }

  @Transactional
  EventResponse create(Long accountId, EventRequest request) {
    Event event =
        new Event(
            accounts.getReferenceById(accountId),
            request.name(),
            request.kind(),
            request.startsOn(),
            request.description());

    if (event.isPast(today())) {
      throw new InvalidInputException(PAST_DATE_MESSAGE, "startsOn");
    }
    return response(events.save(event), null, today());
  }

  @Transactional(readOnly = true)
  EventResponse get(Long accountId, Long id) {
    return response(find(accountId, id));
  }

  /** The date is checked only when it changes, so a past event can still be edited. */
  @Transactional
  EventResponse update(Long accountId, Long id, EventUpdateRequest request) {
    Event event = findActive(accountId, id);

    if (request.getName() != null) {
      event.setName(request.getName());
    }
    if (request.getKind() != null) {
      event.setKind(request.getKind());
    }
    if (request.getStartsOn() != null && !request.getStartsOn().equals(event.getStartsOn())) {
      event.setStartsOn(request.getStartsOn());

      if (event.isPast(today())) {
        throw new InvalidInputException(PAST_DATE_MESSAGE, "startsOn");
      }
    }
    if (request.isDescriptionSet()) {
      event.setDescription(request.getDescription());
    }
    return response(event);
  }

  @Transactional
  EventResponse archive(Long accountId, Long id) {
    Event event = find(accountId, id);

    if (!event.isArchived()) {
      event.setArchivedAt(clock.instant());
    }
    return response(event);
  }

  @Transactional(readOnly = true)
  AttendeeList attendees(Long accountId, Long id, int page) {
    Pageable pageable = Pages.of(page, NEWEST_FIRST);
    Slice<Attendee> slice = attendees.findByEventId(find(accountId, id).getId(), pageable);
    Map<Long, Document> documentsByAttendee =
        documents.findByAttendeeIn(slice.getContent()).stream()
            .collect(
                Collectors.toMap(document -> document.getAttendee().getId(), Function.identity()));

    return new AttendeeList(
        slice
            .map(attendee ->
                AttendeeResponse.from(attendee, documentsByAttendee.get(attendee.getId())))
            .getContent(),
        page,
        slice.hasNext());
  }

  @Transactional(readOnly = true)
  EventTemplate template(Long accountId, Long id) {
    Event event = findActive(accountId, id);
    Template template = event.getTemplate();

    if (template == null) {
      throw new NotFoundException();
    }
    List<EventSummary> otherEvents =
        events.findOthersUsingTemplate(accountId, template.getId(), event.getId()).stream()
            .map(other -> new EventSummary(other.getId(), other.getName()))
            .toList();

    return new EventTemplate(
        TemplateResponse.from(template), templateService.builderToken(template), otherEvents);
  }

  @Transactional
  EventResponse attachTemplate(Long accountId, Long id, Long templateId) {
    Event event = findActive(accountId, id);
    Template template =
        templates
            .findByIdAndAccountIdAndReusableTrueAndArchivedAtIsNull(templateId, accountId)
            .orElseThrow(() ->
                new InvalidInputException("Please choose one of your templates.", "templateId"));
    event.setTemplate(template);

    return response(event);
  }

  /** The event is looked up before the upload too, so that nothing is uploaded for a wrong id. */
  EventResponse uploadTemplate(Long accountId, Long id, List<PdfFile> files, String name) {
    findActive(accountId, id);
    Template template = templateService.upload(accountId, files, name, true);

    try {
      return transaction.execute(status -> {
        Event event = findActive(accountId, id);
        event.setTemplate(templates.save(template));

        return response(event);
      });
    } catch (RuntimeException e) {
      // For example, the event was changed or archived during the upload
      templateService.discard(template);
      throw e;
    }
  }

  private EventResponse response(Event event) {
    return response(
        event,
        attendees.countByEventIds(List.of(event.getId())).stream().findFirst().orElse(null),
        today());
  }

  private static EventResponse response(Event event, EventCounts counts, LocalDate today) {
    return EventResponse.from(
        event,
        counts == null ? 0 : counts.getAttendees(),
        counts == null ? 0 : counts.getSigned(),
        today);
  }

  private LocalDate today() {
    return LocalDate.now(clock);
  }

  private Event find(Long accountId, Long id) {
    return events.findByIdAndAccountId(id, accountId).orElseThrow(NotFoundException::new);
  }

  private Event findActive(Long accountId, Long id) {
    Event event = find(accountId, id);

    if (event.isArchived()) {
      throw new NotFoundException();
    }
    return event;
  }
}
