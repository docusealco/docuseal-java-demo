package com.docuseal.esignature.docuseal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.docuseal.esignature.docuseal.DocusealClient.PdfFile;
import com.docuseal.esignature.docuseal.DocusealClient.RemoteFile;
import com.docuseal.esignature.docuseal.DocusealClient.TemplateResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class DocusealClientTest {

  private static final byte[] PDF = "%PDF-1.7 a waiver".getBytes();
  private static final String API_KEY = "test-api-key-of-the-length-of-a-real-one";
  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  private final RestClient.Builder builder = RestClient.builder();
  private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
  private final DocusealClient client =
      new DocusealClient(
          new DocusealProperties(API_KEY, "user@example.com", "docuseal.com", "", ""),
          Clock.fixed(NOW, ZoneOffset.UTC),
          builder,
          JsonMapper.builder().build());

  @Test
  void uploadsTheFilesAsBase64InsideJson() {
    UUID externalId = UUID.randomUUID();
    server
        .expect(requestTo("https://api.docuseal.com/templates/pdf"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("X-Auth-Token", API_KEY))
        .andExpect(jsonPath("$.name").value("Waiver"))
        .andExpect(jsonPath("$.folder_name").value("Runners"))
        .andExpect(jsonPath("$.external_id").value(externalId.toString()))
        .andExpect(jsonPath("$.shared_link").value(false))
        .andExpect(jsonPath("$.documents[0].name").value("waiver.pdf"))
        .andExpect(jsonPath("$.documents[0].file").value(Base64.getEncoder().encodeToString(PDF)))
        .andRespond(
            withSuccess(
                "{\"id\":7,\"slug\":\"abc\",\"submitters\":[{\"name\":\"First Party\"}]}",
                MediaType.APPLICATION_JSON));

    TemplateResult template =
        client.createTemplateFromPdf(
            "Waiver",
            "Runners",
            externalId,
            List.of(new PdfFile("waiver.pdf", new ByteArrayResource(PDF))));

    assertThat(template.id()).isEqualTo(7);
    assertThat(template.roles()).containsExactly("First Party");
    server.verify();
  }

  /** RestClient reports a failed request as such only when the body fails with an IOException. */
  @Test
  void reportsAFileThatCannotBeReadAsAFailedRequest() {
    InputStreamSource unreadable =
        () -> {
          throw new IOException("The upload is gone");
        };

    assertThatThrownBy(() ->
            client.createTemplateFromPdf(
                "Waiver",
                "Runners",
                UUID.randomUUID(),
                List.of(new PdfFile("waiver.pdf", unreadable))))
        .isInstanceOf(DocusealException.class);
  }

  @Test
  void signsTheEmbedTokensWithTheApiKey() throws Exception {
    String[] token = client.builderToken("organizer@example.com", 7L).split("\\.");
    JsonNode header = decode(token[0]);
    JsonNode claims = decode(token[1]);

    assertThat(header.path("alg").asString()).isEqualTo("HS256");
    assertThat(claims.path("user_email").asString()).isEqualTo("user@example.com");
    assertThat(claims.path("integration_email").asString()).isEqualTo("organizer@example.com");
    assertThat(claims.path("template_id").asLong()).isEqualTo(7);
    assertThat(claims.path("exp").asLong())
        .isEqualTo(NOW.plus(Duration.ofHours(5)).getEpochSecond());

    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(API_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    byte[] signature = mac.doFinal((token[0] + "." + token[1]).getBytes(StandardCharsets.UTF_8));
    assertThat(token[2])
        .isEqualTo(Base64.getUrlEncoder().withoutPadding().encodeToString(signature));

    JsonNode preview = decode(client.documentPreviewToken("abc").split("\\.")[1]);
    assertThat(preview.path("slug").asString()).isEqualTo("abc");
    assertThat(preview.path("preview").asBoolean()).isTrue();

    JsonNode dryRun = decode(client.templatePreviewToken("def", "Client").split("\\.")[1]);
    assertThat(dryRun.path("role").asString()).isEqualTo("Client");
    assertThat(dryRun.path("dry_run").asBoolean()).isTrue();
  }

  @Test
  void refusesToSignATokenWhileDocusealIsNotConfigured() {
    DocusealClient unconfigured =
        new DocusealClient(
            new DocusealProperties("", "", "docuseal.com", "", ""),
            Clock.systemUTC(),
            RestClient.builder(),
            JsonMapper.builder().build());

    assertThatThrownBy(() -> unconfigured.documentPreviewToken("abc"))
        .isInstanceOf(DocusealException.class);
  }

  @Test
  void downloadsAFileWithoutTheApiKey() throws IOException {
    server
        .expect(requestTo("https://files.example.com/blobs/signed.pdf"))
        .andExpect(headerDoesNotExist("X-Auth-Token"))
        .andRespond(withSuccess(PDF, MediaType.APPLICATION_PDF));

    RemoteFile file = client.download("https://files.example.com/blobs/signed.pdf");

    assertThat(file.filename()).isEqualTo("signed.pdf");
    assertThat(file.mediaType()).isEqualTo(MediaType.APPLICATION_PDF);
    assertThat(file.content().readAllBytes()).isEqualTo(PDF);
  }

  @Test
  void reportsAFailedDownloadAndAnErrorStatus() {
    server
        .expect(requestTo("https://files.example.com/gone.pdf"))
        .andRespond(withStatus(HttpStatus.NOT_FOUND));
    server
        .expect(requestTo("https://api.docuseal.com/templates/7"))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"error\":\"Not authenticated\"}"));

    assertThatThrownBy(() -> client.download("https://files.example.com/gone.pdf"))
        .isInstanceOf(DocusealException.class);
    assertThatThrownBy(() -> client.getTemplateRoles(7L))
        .isInstanceOfSatisfying(
            DocusealException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
  }

  private static JsonNode decode(String part) {
    return JsonMapper.builder().build().readTree(Base64.getUrlDecoder().decode(part));
  }
}
