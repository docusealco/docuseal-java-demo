package com.docuseal.esignature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;

import com.docuseal.esignature.docuseal.DocusealClient;
import com.docuseal.esignature.docuseal.DocusealClient.Party;
import com.docuseal.esignature.docuseal.DocusealClient.Signer;
import com.docuseal.esignature.docuseal.DocusealClient.SubmissionResult;
import com.docuseal.esignature.docuseal.DocusealClient.SubmitterResult;
import com.docuseal.esignature.docuseal.DocusealClient.TemplateResult;
import jakarta.servlet.http.Cookie;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The application with a PostgreSQL server from Testcontainers and DocuSeal replaced by a mock. The
 * test classes share this configuration, so there is one application context and one container.
 * Every setting that a developer's {@code .env} file can change is fixed here.
 */
@SpringBootTest(
    properties = {
      "demo.seed=false",
      "docuseal.api-key=test-api-key-of-the-length-of-a-real-one",
      "docuseal.user-email=owner@example.com",
      "docuseal.host=docuseal.com",
      "docuseal.webhook-secret=" + IntegrationTest.WEBHOOK_SECRET,
      "docuseal.webhook-hmac-secret="
    })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class IntegrationTest {

  static final String WEBHOOK_SECRET = "test-webhook-secret";
  static final MockMultipartFile PDF =
      new MockMultipartFile("files", "Waiver.pdf", "application/pdf", "%PDF-1.7".getBytes());

  private static final AtomicLong DOCUSEAL_IDS = new AtomicLong(1000);

  @Autowired protected MockMvcTester mvc;
  @Autowired protected JsonMapper jsonMapper;
  @Autowired protected JdbcTemplate jdbc;
  @MockitoBean protected DocusealClient docuseal;

  /** The last submission the mock created, with the signers as DocuSeal would return them. */
  protected SubmissionResult lastSubmission;

  @BeforeEach
  void answerAsDocuseal() {
    given(docuseal.createTemplateFromPdf(any(), any(), any(), any()))
        .willAnswer(invocation ->
            new TemplateResult(
                DOCUSEAL_IDS.incrementAndGet(),
                UUID.randomUUID().toString(),
                List.of(new Party("First Party"))));
    answerSubmissionsWith(this::createSubmission);
  }

  /** Replaces how the mock answers when a submission is created. */
  protected void answerSubmissionsWith(Answer<SubmissionResult> answer) {
    willAnswer(answer).given(docuseal).createSubmission(anyLong(), any(), anyBoolean(), any());
  }

  protected SubmissionResult createSubmission(InvocationOnMock invocation) {
    List<Signer> signers = invocation.getArgument(1);

    lastSubmission =
        new SubmissionResult(
            DOCUSEAL_IDS.incrementAndGet(),
            signers.stream()
                .map(signer ->
                    new SubmitterResult(
                        DOCUSEAL_IDS.incrementAndGet(),
                        UUID.randomUUID().toString(),
                        signer.externalId().toString()))
                .toList());

    return lastSubmission;
  }

  /** Signs up a new account and returns its session cookie. */
  protected Cookie signUp() {
    return signUp(UUID.randomUUID() + "@example.com", "password");
  }

  protected Cookie signUp(String email, String password) {
    String account =
        "{\"name\":\"Testers\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    MvcTestResult result = postJson("/api/accounts", account);
    assertThat(result).hasStatus(HttpStatus.CREATED);

    return result.getResponse().getCookie("SESSION");
  }

  protected JsonNode createEvent(Cookie session, String name) {
    String event =
        "{\"name\":\"%s\",\"kind\":\"sport\",\"startsOn\":\"%s\"}"
            .formatted(name, LocalDate.now().plusYears(1));

    return json(
        mvc.post()
            .uri("/api/events")
            .cookie(session)
            .contentType(MediaType.APPLICATION_JSON)
            .content(event)
            .exchange());
  }

  /** Creates an event with an uploaded template, which opens its registration. */
  protected JsonNode createEventWithTemplate(Cookie session, String name) {
    long id = createEvent(session, name).path("id").asLong();

    return json(
        mvc.post()
            .uri("/api/events/{id}/template", id)
            .multipart()
            .file(PDF)
            .cookie(session)
            .exchange());
  }

  protected MvcTestResult postJson(String uri, String body) {
    return mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
  }

  protected MvcTestResult postJson(String uri, Cookie session, String body) {
    return mvc.post()
        .uri(uri)
        .cookie(session)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  /** Sends a webhook the way DocuSeal does, with the configured secret. */
  protected MvcTestResult postWebhook(String body) {
    return mvc.post()
        .uri("/api/webhooks/docuseal")
        .header("X-Webhook-Secret", WEBHOOK_SECRET)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  protected JsonNode json(MvcTestResult result) {
    assertThat(result).hasStatus2xxSuccessful();
    try {
      return jsonMapper.readTree(result.getResponse().getContentAsString());
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Waits until another database session is waiting for a row lock that this test holds. */
  protected void awaitSessionWaitingForLock() {
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() ->
            jdbc.queryForObject(
                    "select count(*) from pg_stat_activity where wait_event_type = 'Lock'",
                    Integer.class)
                > 0);
  }
}
