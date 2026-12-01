package com.docuseal.esignature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.docuseal.esignature.document.SubmissionService;
import com.docuseal.esignature.document.SubmitterEvent;
import com.docuseal.esignature.docuseal.DocusealClient.RemoteFile;
import com.docuseal.esignature.docuseal.DocusealClient.SubmissionResult;
import com.docuseal.esignature.docuseal.DocusealClient.SubmitterResult;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** The API as the single-page app and DocuSeal use it, with DocuSeal itself replaced by a mock. */
class ApiTests extends IntegrationTest {

  private static final String ADA = "{\"name\":\"Ada\",\"email\":\"ada@example.com\"}";
  private static final String INVITATION =
      "{\"signers\":[{\"name\":\"Ada\",\"role\":\"First Party\"}]}";

  @Autowired private TransactionTemplate transaction;
  @Autowired private SubmissionService submissionService;

  @Test
  void paginatesTenPerPageWhateverTheClientAsksFor() {
    Cookie session = signUp();
    for (int i = 0; i < 11; i++) {
      createEvent(session, "Event " + i);
    }

    JsonNode firstPage =
        json(mvc.get().uri("/api/events?size=3&sort=name,desc").cookie(session).exchange());
    JsonNode secondPage = json(mvc.get().uri("/api/events?page=2").cookie(session).exchange());

    assertThat(firstPage.path("data").size()).isEqualTo(10);
    assertThat(firstPage.path("hasNextPage").asBoolean()).isTrue();
    assertThat(firstPage.path("data").path(0).path("name").asString()).isEqualTo("Event 0");
    assertThat(secondPage.path("data").size()).isEqualTo(1);
    assertThat(secondPage.path("page").asInt()).isEqualTo(2);
  }

  @Test
  void updatesOnlyWhatAPatchContains() {
    Cookie session = signUp();
    long id = createEvent(session, "Before").path("id").asLong();
    json(patchEvent(session, id, "{\"description\":\"Bring shoes\"}"));

    JsonNode renamed = json(patchEvent(session, id, "{\"name\":\"After\"}"));
    JsonNode cleared = json(patchEvent(session, id, "{\"description\":null}"));

    assertThat(renamed.path("name").asString()).isEqualTo("After");
    assertThat(renamed.path("description").asString()).isEqualTo("Bring shoes");
    assertThat(cleared.path("name").asString()).isEqualTo("After");
    assertThat(cleared.path("description").isNull()).isTrue();
    assertThat(patchEvent(session, id, "{\"name\":\" \"}"))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
  }

  /**
   * Another transaction changes the event and holds its row. The request has read the old version,
   * waits for the row and then finds the new one.
   */
  @Test
  void refusesAChangeOfARecordThatAnotherRequestChanged() {
    Cookie session = signUp();
    long id = createEvent(session, "Before").path("id").asLong();

    CompletableFuture<MvcTestResult> request =
        transaction.execute(status -> {
          jdbc.update("update events set version = version + 1 where id = ?", id);
          CompletableFuture<MvcTestResult> started =
              CompletableFuture.supplyAsync(() -> patchEvent(session, id, "{\"name\":\"After\"}"));
          awaitSessionWaitingForLock();

          return started;
        });

    assertThat(request.join())
        .hasStatus(HttpStatus.CONFLICT)
        .bodyJson()
        .isLenientlyEqualTo(
            "{\"message\":\"This record was changed in the meantime. Please reload and try again.\"}");
  }

  @Test
  void registersAnAttendeeOncePerEmailAndFollowsTheWebhooks() {
    Cookie session = signUp();
    JsonNode event = createEventWithTemplate(session, "Marathon");
    long eventId = event.path("id").asLong();
    assertThat(event.path("template").path("name").asString()).isEqualTo("Waiver");

    String registrations = registrationsOf(event);
    MvcTestResult registered = postJson(registrations, ADA);
    assertThat(registered).hasStatus(HttpStatus.CREATED);
    assertThat(postJson(registrations, ADA))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
        .bodyJson()
        .extractingPath("$.errors.email")
        .isNotNull();

    JsonNode attendees =
        json(mvc.get().uri("/api/events/{id}/attendees", eventId).cookie(session).exchange())
            .path("data");
    assertThat(attendees.size()).isEqualTo(1);
    assertThat(attendees.path(0).path("status").asString()).isEqualTo("awaiting");

    String slug = json(registered).path("signingSlug").asString();
    long documentId = registrationDocument(session).path("id").asLong();
    assertThat(registrationDocument(session).path("signers").path(0).path("signingSlug").asString())
        .isEqualTo(slug);

    SubmitterResult signer = lastSubmission.submitters().getFirst();
    assertThat(postWebhook(formEvent("form.viewed", signer, "opened_at"))).hasStatusOk();
    assertThat(statusOf(session, documentId)).isEqualTo("opened");
    assertThat(postWebhook(formEvent("form.completed", signer, "completed_at"))).hasStatusOk();

    JsonNode signed = document(session, documentId);
    assertThat(signed.path("status").asString()).isEqualTo("completed");
    assertThat(signed.path("completedAt").asString()).isEqualTo("2026-12-01T10:00:00Z");
  }

  /**
   * The same email is registered from another browser while DocuSeal is answering, so the check
   * before the DocuSeal call passes and the unique index decides.
   */
  @Test
  void archivesTheSubmissionOfARegistrationThatLostToAnother() {
    String registrations = registrationsOf(createEventWithTemplate(signUp(), "Relay"));
    whileDocusealAnswersTheFirstRequest(() -> postJson(registrations, ADA), HttpStatus.CREATED);

    assertThat(postJson(registrations, ADA))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
        .bodyJson()
        .extractingPath("$.errors.email")
        .isNotNull();

    verify(docuseal).archiveSubmission(lastSubmission.id());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from submissions where docuseal_id = ?",
                Integer.class,
                lastSubmission.id()))
        .isZero();
  }

  @Test
  void archivesASubmissionThatComesBackWithoutItsSigner() {
    Cookie session = signUp();
    long templateId =
        json(mvc.post().uri("/api/templates").multipart().file(PDF).cookie(session).exchange())
            .path("id")
            .asLong();
    answerSubmissionsWith(invocation -> new SubmissionResult(77L, List.of()));

    String document =
        "{\"templateId\":%d,\"signers\":[{\"name\":\"Ada\",\"role\":\"First Party\"}]}"
            .formatted(templateId);
    assertThat(postJson("/api/documents", session, document)).hasStatus(HttpStatus.BAD_GATEWAY);

    verify(docuseal).archiveSubmission(77L);
  }

  @Test
  void refusesAnUploadWithoutAFile() {
    assertThat(mvc.post().uri("/api/templates").multipart().cookie(signUp()))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
        .bodyJson()
        .isLenientlyEqualTo(
            """
            {
              "message": "Please upload at least one PDF.",
              "errors": {"files": ["Please upload at least one PDF."]}
            }
            """);
  }

  @Test
  void refusesAnUploadThatIsNotAPdf() {
    assertThat(
            mvc.post()
                .uri("/api/templates")
                .multipart()
                .file(new MockMultipartFile("files", "notes.txt", "text/plain", "x".getBytes()))
                .cookie(signUp()))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Please upload PDF files only.\"}");

    verify(docuseal, never()).createTemplateFromPdf(any(), any(), any(), any());
  }

  @Test
  void sendsADraftOnceAndArchivesIt() {
    Cookie session = signUp();
    JsonNode draft = uploadDraft(session);
    long id = draft.path("id").asLong();
    assertThat(draft.path("status").asString()).isEqualTo("draft");

    JsonNode sent = json(send(session, id));
    assertThat(sent.path("status").asString()).isEqualTo("awaiting");
    assertThat(sent.path("signers").path(0).path("name").asString()).isEqualTo("Ada");
    assertThat(send(session, id)).hasStatus(HttpStatus.NOT_FOUND);

    String archive = "/api/documents/" + id + "/archive";
    JsonNode archived = json(mvc.post().uri(archive).cookie(session).exchange());
    assertThat(archived.path("archivedAt").isNull()).isFalse();
    assertThat(json(mvc.post().uri(archive).cookie(session).exchange()).path("archivedAt"))
        .isEqualTo(archived.path("archivedAt"));
    verify(docuseal).archiveSubmission(lastSubmission.id());
  }

  /**
   * The draft is sent by another request while DocuSeal is answering this one, so this submission
   * is the one nobody will ever see.
   */
  @Test
  void archivesTheSubmissionOfASendThatLostToAnother() {
    Cookie session = signUp();
    long id = uploadDraft(session).path("id").asLong();
    whileDocusealAnswersTheFirstRequest(() -> send(session, id), HttpStatus.OK);

    assertThat(send(session, id)).hasStatus(HttpStatus.NOT_FOUND);

    verify(docuseal).archiveSubmission(lastSubmission.id());
  }

  @Test
  void refusesAWebhookWithoutTheSecret() {
    String body = "{\"event_type\":\"form.viewed\",\"data\":{\"id\":1}}";

    assertThat(postJson("/api/webhooks/docuseal", body)).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(
            mvc.post()
                .uri("/api/webhooks/docuseal")
                .header("X-Webhook-Secret", "wrong")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void acceptsAWebhookThatMatchesNothing() {
    assertThat(
            postWebhook(
                "{\"event_type\":\"form.viewed\",\"data\":{\"id\":1,\"external_id\":\"other-app\"}}"))
        .hasStatusOk();
    assertThat(postWebhook("{\"event_type\":\"template.created\",\"data\":{\"id\":1}}"))
        .hasStatusOk();
    assertThat(postWebhook("not json")).hasStatus(HttpStatus.BAD_REQUEST);
  }

  /**
   * DocuSeal can deliver two webhooks about one signer at the same moment. The first one holds the
   * signer's row until it is done, so the second one does not write back what it read before.
   */
  @Test
  void keepsWhatTwoWebhooksAboutOneSignerRecordAtTheSameTime() {
    Cookie session = signUp();
    postJson(registrationsOf(createEventWithTemplate(session, "Sprint")), ADA);
    SubmitterResult signer = lastSubmission.submitters().getFirst();
    Instant openedAt = Instant.parse("2026-12-01T09:00:00Z");

    CompletableFuture<MvcTestResult> completed =
        transaction.execute(status -> {
          submissionService.recordSubmitterEvent(
              UUID.fromString(signer.externalId()), signer.id(), SubmitterEvent.OPENED, openedAt);
          CompletableFuture<MvcTestResult> started =
              CompletableFuture.supplyAsync(
                  () -> postWebhook(formEvent("form.completed", signer, "completed_at")));
          awaitSessionWaitingForLock();

          return started;
        });
    assertThat(completed.join()).hasStatusOk();

    Map<String, Object> times =
        jdbc.queryForMap(
            "select opened_at, completed_at from submitters where docuseal_id = ?", signer.id());
    assertThat(times.get("opened_at")).isNotNull();
    assertThat(times.get("completed_at")).isNotNull();
    assertThat(registrationDocument(session).path("status").asString()).isEqualTo("completed");
  }

  @Test
  void expiresASubmissionThatWasNotCompleted() {
    Cookie session = signUp();
    postJson(registrationsOf(createEventWithTemplate(session, "Hike")), ADA);
    String expired =
        """
        {"event_type": "submission.expired",
         "data": {"id": %d, "expire_at": "2026-12-31T00:00:00.000Z",
                  "submitters": [{"external_id": "%s"}]}}
        """;
    String externalId = lastSubmission.submitters().getFirst().externalId();

    assertThat(postWebhook(expired.formatted(lastSubmission.id(), UUID.randomUUID())))
        .hasStatusOk();
    assertThat(registrationDocument(session).path("status").asString()).isEqualTo("awaiting");

    assertThat(postWebhook(expired.formatted(lastSubmission.id(), externalId))).hasStatusOk();
    assertThat(registrationDocument(session).path("status").asString()).isEqualTo("expired");
  }

  /** A file from DocuSeal is passed on whole; byte ranges are neither offered nor served. */
  @Test
  void downloadsTheSignedDocumentWhole() throws Exception {
    Cookie session = signUp();
    long id = uploadDraft(session).path("id").asLong();
    json(send(session, id));
    byte[] pdf = "%PDF-1.7 signed".getBytes();
    given(docuseal.getSignedDocumentUrl(lastSubmission.id()))
        .willReturn(Optional.of("https://files.example.com/signed.pdf"));
    given(docuseal.download("https://files.example.com/signed.pdf"))
        .willAnswer(invocation ->
            new RemoteFile("signed.pdf", MediaType.APPLICATION_PDF, new ByteArrayInputStream(pdf)));

    for (String range : new String[] {null, "bytes=0-3"}) {
      MvcTestResult result =
          mvc.get()
              .uri("/api/documents/{id}/download", id)
              .cookie(session)
              .headers(headers -> {
                if (range != null) {
                  headers.set(HttpHeaders.RANGE, range);
                }
              })
              .exchange();

      assertThat(result)
          .hasStatusOk()
          .hasContentType(MediaType.APPLICATION_PDF)
          .doesNotContainHeader(HttpHeaders.ACCEPT_RANGES);
      assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
          .contains("attachment")
          .contains("signed.pdf");
      assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(pdf);
    }
  }

  /**
   * Makes another request finish while DocuSeal is still answering the first one that creates a
   * submission, which is how two requests overlap in production.
   */
  private void whileDocusealAnswersTheFirstRequest(
      Supplier<MvcTestResult> other, HttpStatus expected) {
    AtomicBoolean first = new AtomicBoolean(true);

    answerSubmissionsWith(invocation -> {
      if (first.getAndSet(false)) {
        int status = CompletableFuture.supplyAsync(other).join().getResponse().getStatus();
        assertThat(HttpStatus.valueOf(status)).isEqualTo(expected);
      }
      return createSubmission(invocation);
    });
  }

  private MvcTestResult patchEvent(Cookie session, long id, String body) {
    return mvc.patch()
        .uri("/api/events/{id}", id)
        .cookie(session)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private JsonNode uploadDraft(Cookie session) {
    return json(
        mvc.post().uri("/api/documents/upload").multipart().file(PDF).cookie(session).exchange());
  }

  private MvcTestResult send(Cookie session, long id) {
    return postJson("/api/documents/" + id + "/send", session, INVITATION);
  }

  private static String registrationsOf(JsonNode event) {
    return "/api/public/events/" + event.path("slug").asString() + "/registrations";
  }

  /** The only document of an account that has one registration. */
  private JsonNode registrationDocument(Cookie session) {
    JsonNode documents =
        json(mvc.get().uri("/api/documents?tab=registrations").cookie(session).exchange())
            .path("data");
    assertThat(documents.size()).isEqualTo(1);

    return documents.path(0);
  }

  private JsonNode document(Cookie session, long id) {
    return json(mvc.get().uri("/api/documents/{id}", id).cookie(session).exchange());
  }

  private String statusOf(Cookie session, long documentId) {
    return document(session, documentId).path("status").asString();
  }

  private static String formEvent(String type, SubmitterResult signer, String timeProperty) {
    return """
    {"event_type": "%s",
     "data": {"id": %d, "external_id": "%s", "%s": "2026-12-01T10:00:00.000Z"}}
    """
        .formatted(type, signer.id(), signer.externalId(), timeProperty);
  }
}
