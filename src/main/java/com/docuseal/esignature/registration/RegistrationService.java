package com.docuseal.esignature.registration;

import com.docuseal.esignature.document.Document;
import com.docuseal.esignature.document.DocumentRepository;
import com.docuseal.esignature.document.SigningStatus;
import com.docuseal.esignature.document.Submission;
import com.docuseal.esignature.document.SubmissionRepository;
import com.docuseal.esignature.document.SubmissionService;
import com.docuseal.esignature.document.Submitter;
import com.docuseal.esignature.document.SubmitterRepository;
import com.docuseal.esignature.docuseal.DocusealClient;
import com.docuseal.esignature.docuseal.DocusealClient.RemoteFile;
import com.docuseal.esignature.docuseal.DocusealClient.Signer;
import com.docuseal.esignature.docuseal.DocusealException;
import com.docuseal.esignature.event.Attendee;
import com.docuseal.esignature.event.AttendeeRepository;
import com.docuseal.esignature.event.Event;
import com.docuseal.esignature.event.EventKind;
import com.docuseal.esignature.event.EventRepository;
import com.docuseal.esignature.web.BadGatewayException;
import com.docuseal.esignature.web.InvalidInputException;
import com.docuseal.esignature.web.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What an attendee or a signer does without an account. Registering calls DocuSeal outside the
 * database transaction, as {@code DocumentService} describes.
 */
@Service
class RegistrationService {

  private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);
  private static final String ALREADY_REGISTERED =
      "This email is already registered for this event.";

  private final EventRepository events;
  private final AttendeeRepository attendees;
  private final DocumentRepository documents;
  private final SubmissionRepository submissions;
  private final SubmitterRepository submitters;
  private final SubmissionService submissionService;
  private final DocusealClient docuseal;
  private final TransactionTemplate transaction;
  private final Clock clock;

  RegistrationService(
      EventRepository events,
      AttendeeRepository attendees,
      DocumentRepository documents,
      SubmissionRepository submissions,
      SubmitterRepository submitters,
      SubmissionService submissionService,
      DocusealClient docuseal,
      TransactionTemplate transaction,
      Clock clock) {
    this.events = events;
    this.attendees = attendees;
    this.documents = documents;
    this.submissions = submissions;
    this.submitters = submitters;
    this.submissionService = submissionService;
    this.docuseal = docuseal;
    this.transaction = transaction;
    this.clock = clock;
  }

  record Registration(String name, String signingSlug, boolean completed) {}

  record Registered(Long eventId, Registration registration) {}

  record PublicEvent(
      String slug,
      String name,
      EventKind kind,
      LocalDate startsOn,
      String description,
      String organizerName,
      String documentName,
      boolean registrationOpen,
      Registration registration) {}

  record PublicEventSummary(String slug, String name, EventKind kind, LocalDate startsOn) {}

  record PublicSubmitter(
      String slug,
      String name,
      String email,
      SigningStatus status,
      Instant completedAt,
      String documentName,
      String organizerName,
      PublicEventSummary event) {}

  /**
   * @param registrations the registrations this browser made, as event id to signing slug
   */
  @Transactional(readOnly = true)
  PublicEvent event(String slug, Map<Long, String> registrations) {
    Event event = findEvent(slug);
    String registeredSlug = registrations.get(event.getId());
    Registration registration =
        registeredSlug == null
            ? null
            : attendees
                .findByEventIdAndSubmitterSlug(event.getId(), registeredSlug)
                .map(attendee ->
                    new Registration(
                        attendee.getName(),
                        attendee.getSubmitter().getSlug(),
                        attendee.getSubmitter().getCompletedAt() != null))
                .orElse(null);

    return new PublicEvent(
        event.getSlug(),
        event.getName(),
        event.getKind(),
        event.getStartsOn(),
        event.getDescription(),
        event.getAccount().getName(),
        event.getTemplate() == null ? null : event.getTemplate().getName(),
        event.isRegistrationOpen(today()),
        registration);
  }

  /** Creates the DocuSeal submission, the attendee and the attendee's document. */
  Registered register(String slug, String name, String email) {
    Event event = findEvent(slug);

    if (!event.isRegistrationOpen(today())) {
      throw new InvalidInputException(
          event.isPast(today())
              ? "Registration is closed for this event."
              : "Registration is not open yet. Please check back later.");
    }
    if (attendees.existsByEventIdAndEmail(event.getId(), email)) {
      throw new InvalidInputException(ALREADY_REGISTERED, "email");
    }

    Submission submission = createSubmission(event, name, email);
    Submitter submitter = submission.getSubmitters().getFirst();
    try {
      transaction.executeWithoutResult(status -> {
        if (!events.existsByIdAndTemplateAndArchivedAtIsNull(event.getId(), event.getTemplate())) {
          throw new NotFoundException();
        }
        submissions.save(submission);
        Attendee attendee = attendees.saveAndFlush(new Attendee(event, submitter, name, email));
        documents.save(new Document(event.getAccount(), event.getTemplate(), submission, attendee));
      });
    } catch (RuntimeException e) {
      submissionService.discard(submission);

      if (e instanceof DataIntegrityViolationException) {
        // The same email was registered at the same moment
        throw new InvalidInputException(ALREADY_REGISTERED, "email");
      }
      throw e;
    }
    return new Registered(event.getId(), new Registration(name, submitter.getSlug(), false));
  }

  @Transactional(readOnly = true)
  PublicSubmitter submitter(String slug) {
    Submitter submitter = findSubmitter(slug);
    Submission submission = submitter.getSubmission();
    PublicEventSummary event =
        attendees
            .findBySubmitter(submitter)
            .map(Attendee::getEvent)
            .map(item ->
                new PublicEventSummary(
                    item.getSlug(), item.getName(), item.getKind(), item.getStartsOn()))
            .orElse(null);

    return new PublicSubmitter(
        submitter.getSlug(),
        submitter.getName(),
        submitter.getEmail(),
        submitter.getStatus(),
        submitter.getCompletedAt(),
        submission.getTemplate().getName(),
        submission.getAccount().getName(),
        event);
  }

  RemoteFile downloadSignedCopy(String slug) {
    return docuseal
        .getSignedDocumentUrl(findSubmitter(slug).getSubmission().getDocusealId())
        .map(docuseal::download)
        .orElseThrow(NotFoundException::new);
  }

  private Submission createSubmission(Event event, String name, String email) {
    Signer signer =
        new Signer(
            name,
            email,
            null,
            UUID.randomUUID(),
            Map.of("Full Name", name),
            Map.of("event_id", event.getId()));

    try {
      return submissionService.createInDocuseal(
          event.getAccount(), event.getTemplate(), List.of(signer), false, null);
    } catch (DocusealException e) {
      log.error("DocuSeal request failed", e);

      throw new BadGatewayException(
          "Registration is unavailable right now. Please contact the organizer.");
    }
  }

  private LocalDate today() {
    return LocalDate.now(clock);
  }

  private Event findEvent(String slug) {
    return events.findBySlugAndArchivedAtIsNull(slug).orElseThrow(NotFoundException::new);
  }

  private Submitter findSubmitter(String slug) {
    return submitters.findBySlug(slug).orElseThrow(NotFoundException::new);
  }
}
