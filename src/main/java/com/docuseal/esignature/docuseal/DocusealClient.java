package com.docuseal.esignature.docuseal;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.io.InputStreamSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.databind.PropertyNamingStrategies.SnakeCaseStrategy;
import tools.jackson.databind.annotation.JsonNaming;
import tools.jackson.databind.json.JsonMapper;

/** Every call to the DocuSeal API and every embed token of the app. */
@Component
public class DocusealClient {

  private static final Duration TOKEN_TTL = Duration.ofHours(5);
  private static final DateTimeFormatter EXPIRE_AT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

  private final DocusealProperties properties;
  private final Clock clock;
  private final JsonMapper jsonMapper;
  private final RestClient restClient;

  /** Files are not on the API host, so they are fetched without the API key. */
  private final RestClient downloadClient;

  /** Signs the embed tokens with the API key (HS256), or null while DocuSeal is not configured. */
  private final JwtEncoder tokenEncoder;

  DocusealClient(
      DocusealProperties properties,
      Clock clock,
      RestClient.Builder restClientBuilder,
      JsonMapper jsonMapper) {
    this.properties = properties;
    this.clock = clock;
    this.jsonMapper = jsonMapper;
    this.downloadClient = restClientBuilder.clone().build();
    this.tokenEncoder =
        properties.isConfigured()
            ? NimbusJwtEncoder.withSecretKey(
                    new SecretKeySpec(
                        properties.apiKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .build()
            : null;
    this.restClient =
        restClientBuilder
            .baseUrl(properties.apiUrl())
            .defaultHeader("X-Auth-Token", properties.apiKey())
            .defaultStatusHandler(
                HttpStatusCode::isError,
                (request, response) -> {
                  throw new DocusealException(
                      response.getStatusCode(),
                      new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
                })
            .build();
  }

  public record TemplateResult(Long id, String slug, List<Party> submitters) {

    public List<String> roles() {
      return submitters == null ? List.of() : submitters.stream().map(Party::name).toList();
    }
  }

  public record Party(String name) {}

  public record SubmissionResult(Long id, List<SubmitterResult> submitters) {}

  @JsonNaming(SnakeCaseStrategy.class)
  public record SubmitterResult(Long id, String slug, String externalId) {}

  @JsonNaming(SnakeCaseStrategy.class)
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Signer(
      String name,
      String email,
      String role,
      UUID externalId,
      Map<String, String> values,
      Map<String, Object> metadata) {

    public Signer(String name, String email, String role) {
      this(name, email, role, UUID.randomUUID(), null, null);
    }
  }

  public record Message(String subject, String body) {}

  public record RemoteFile(String filename, MediaType mediaType, InputStream content) {}

  /** An uploaded PDF. The content is opened only while it is sent to DocuSeal. */
  public record PdfFile(String filename, InputStreamSource content) {}

  @JsonNaming(SnakeCaseStrategy.class)
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private record SubmissionRequest(
      Long templateId,
      boolean sendEmail,
      Message message,
      List<Signer> submitters,
      String expireAt) {}

  private record SubmissionDocuments(List<SubmissionDocument> documents) {}

  private record SubmissionDocument(String url) {}

  @JsonNaming(SnakeCaseStrategy.class)
  private record SubmissionDetails(String auditLogUrl) {}

  /**
   * DocuSeal takes the files as base64 inside JSON. The body is written as a stream, so that the
   * files, which can be large, are never held in memory.
   */
  public TemplateResult createTemplateFromPdf(
      String name, String folderName, UUID externalId, List<PdfFile> files) {
    return request(() ->
        restClient
            .post()
            .uri("/templates/pdf")
            .contentType(MediaType.APPLICATION_JSON)
            .body(out -> writeTemplate(out, name, folderName, externalId, files))
            .retrieve()
            .body(TemplateResult.class));
  }

  private void writeTemplate(
      OutputStream out, String name, String folderName, UUID externalId, List<PdfFile> files)
      throws IOException {
    try (JsonGenerator json = jsonMapper.createGenerator(StreamUtils.nonClosing(out))) {
      json.writeStartObject();
      json.writeStringProperty("name", name);
      json.writeStringProperty("folder_name", folderName);
      json.writeStringProperty("external_id", externalId.toString());
      json.writeBooleanProperty("shared_link", false);
      json.writeArrayPropertyStart("documents");
      for (PdfFile file : files) {
        json.writeStartObject();
        json.writeStringProperty("name", file.filename());
        json.writeName("file");
        try (InputStream content = file.content().getInputStream()) {
          json.writeBinary(content, -1);
        }
        json.writeEndObject();
      }
      json.writeEndArray();
      json.writeEndObject();
    } catch (JacksonIOException e) {
      // Jackson reports a failed read or write unchecked; RestClient expects the IOException
      throw e.getCause();
    }
  }

  public List<String> getTemplateRoles(Long templateId) {
    return request(() ->
            restClient
                .get()
                .uri("/templates/{id}", templateId)
                .retrieve()
                .body(TemplateResult.class))
        .roles();
  }

  public void archiveTemplate(Long templateId) {
    request(
        () -> restClient.delete().uri("/templates/{id}", templateId).retrieve().toBodilessEntity());
  }

  /** Creates a submission that expires in a month. Signers are matched back by external id. */
  public SubmissionResult createSubmission(
      Long templateId, List<Signer> signers, boolean sendEmail, Message message) {
    String expireAt = EXPIRE_AT.format(clock.instant().atOffset(ZoneOffset.UTC).plusMonths(1));
    SubmissionRequest body =
        new SubmissionRequest(templateId, sendEmail, message, signers, expireAt);

    try {
      return request(() ->
          restClient
              .post()
              .uri("/submissions/init")
              .body(body)
              .retrieve()
              .body(SubmissionResult.class));
    } catch (DocusealException e) {
      if (HttpStatus.UNPROCESSABLE_CONTENT.equals(e.getStatusCode())
          && e.getResponseBody().contains("does not contain fields")) {
        throw new TemplateWithoutFieldsException(e);
      }
      throw e;
    }
  }

  public void archiveSubmission(Long submissionId) {
    request(() ->
        restClient.delete().uri("/submissions/{id}", submissionId).retrieve().toBodilessEntity());
  }

  public Optional<String> getSignedDocumentUrl(Long submissionId) {
    SubmissionDocuments result =
        request(() ->
            restClient
                .get()
                .uri("/submissions/{id}/documents?merge=true", submissionId)
                .retrieve()
                .body(SubmissionDocuments.class));

    return Optional.ofNullable(result.documents()).stream()
        .flatMap(List::stream)
        .findFirst()
        .map(SubmissionDocument::url);
  }

  public Optional<String> getAuditLogUrl(Long submissionId) {
    SubmissionDetails result =
        request(() ->
            restClient
                .get()
                .uri("/submissions/{id}", submissionId)
                .retrieve()
                .body(SubmissionDetails.class));

    return Optional.ofNullable(result.auditLogUrl());
  }

  /** Opens a file URL returned by DocuSeal. The caller closes the stream. */
  public RemoteFile download(String url) {
    URI uri;
    try {
      uri = URI.create(url);
    } catch (IllegalArgumentException e) {
      throw new DocusealException("File download failed: " + e.getMessage(), e);
    }
    String filename = uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1);

    return request(() ->
        downloadClient
            .get()
            .uri(uri)
            .exchange(
                (request, response) -> {
                  if (!response.getStatusCode().is2xxSuccessful()) {
                    response.close();
                    throw new DocusealException(
                        "File download answered " + response.getStatusCode());
                  }
                  return new RemoteFile(
                      filename.isEmpty() ? "document.pdf" : filename,
                      mediaType(response.getHeaders()),
                      response.getBody());
                },
                false));
  }

  public String builderToken(String integrationEmail, Long templateId) {
    return sign(
        token()
            .claim("user_email", properties.userEmail())
            .claim("integration_email", integrationEmail)
            .claim("template_id", templateId));
  }

  public String documentPreviewToken(String submitterSlug) {
    return sign(token().claim("slug", submitterSlug).claim("preview", true));
  }

  public String templatePreviewToken(String templateSlug, String role) {
    return sign(token().claim("slug", templateSlug).claim("role", role).claim("dry_run", true));
  }

  private JwtClaimsSet.Builder token() {
    return JwtClaimsSet.builder().expiresAt(clock.instant().plus(TOKEN_TTL));
  }

  private String sign(JwtClaimsSet.Builder claims) {
    if (tokenEncoder == null) {
      throw new DocusealException("DocuSeal is not configured");
    }
    try {
      return tokenEncoder.encode(JwtEncoderParameters.from(claims.build())).getTokenValue();
    } catch (JwtException e) {
      throw new DocusealException("The embed token could not be signed: " + e.getMessage(), e);
    }
  }

  /**
   * Error statuses become a {@link DocusealException} in the status handler of the client; this
   * covers the rest: no connection, a timeout, or an answer that is empty or cannot be read.
   */
  private <T> T request(Supplier<T> call) {
    T result;
    try {
      result = call.get();
    } catch (RestClientException e) {
      throw new DocusealException(e.getMessage(), e);
    }
    if (result == null) {
      throw new DocusealException("DocuSeal answered with an empty body");
    }
    return result;
  }

  private static MediaType mediaType(HttpHeaders headers) {
    try {
      MediaType mediaType = headers.getContentType();

      return mediaType == null ? MediaType.APPLICATION_PDF : mediaType;
    } catch (InvalidMediaTypeException e) {
      return MediaType.APPLICATION_PDF;
    }
  }
}
