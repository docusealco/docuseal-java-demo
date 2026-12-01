package com.docuseal.esignature;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * What the application does for every request: the session, the error shape, the checks in front of
 * the API and the single-page app next to it. Starting it also runs the migrations and checks the
 * entities against the tables they create.
 */
class EsignatureJavaDemoApplicationTests extends IntegrationTest {

  private static final String OVERSIZED_JSON = "{\"email\":\"" + "a".repeat(1_100_000) + "\"}";

  @Test
  void answersWithoutASessionInTheErrorShape() {
    assertThat(mvc.get().uri("/api/events"))
        .hasStatus(HttpStatus.UNAUTHORIZED)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Unauthorized\"}");
  }

  @Test
  void answersNotFoundForARecordThatDoesNotExist() {
    assertThat(mvc.get().uri("/api/events/{id}", 999_999).cookie(signUp()))
        .hasStatus(HttpStatus.NOT_FOUND)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Not Found\"}");
  }

  @Test
  void refusesAMalformedIdOrPage() {
    Cookie session = signUp();

    assertThat(mvc.get().uri("/api/events/abc").cookie(session))
        .hasStatus(HttpStatus.BAD_REQUEST)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Bad Request\"}");
    assertThat(mvc.get().uri("/api/events?page=0").cookie(session))
        .hasStatus(HttpStatus.BAD_REQUEST);
    assertThat(mvc.get().uri("/api/documents?tab=unknown").cookie(session))
        .hasStatus(HttpStatus.BAD_REQUEST);
  }

  @Test
  void reportsInvalidInputPerField() {
    assertThat(
            postJson("/api/accounts", "{\"name\":\" \",\"email\":\"nobody\",\"password\":\"1\"}"))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
        .bodyJson()
        .isLenientlyEqualTo(
            """
            {
              "message": "Please enter the organization name.",
              "errors": {
                "name": ["Please enter the organization name."],
                "email": ["Please enter a valid email address."],
                "password": ["The password must be at least 6 characters long."]
              }
            }
            """);
    assertThat(
            postJson(
                "/api/events",
                signUp(),
                "{\"name\":\"Run\",\"kind\":\"picnic\",\"startsOn\":\"2999-01-01\"}"))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
        .bodyJson()
        .extractingPath("$.errors.kind")
        .isNotNull();
  }

  @Test
  void signsInAndOut() {
    String email = "organizer-" + System.nanoTime() + "@example.com";
    signUp(email, "correct horse");

    assertThat(
            postJson("/api/session", "{\"email\":\"%s\",\"password\":\"wrong\"}".formatted(email)))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"The email or password is incorrect.\"}");

    MvcTestResult signedIn =
        postJson(
            "/api/session",
            "{\"email\":\" %s \",\"password\":\"correct horse\"}".formatted(email.toUpperCase()));
    assertThat(json(signedIn).path("account").path("email").asString()).isEqualTo(email);

    Cookie session = signedIn.getResponse().getCookie("SESSION");
    assertThat(currentAccount(session).path("email").asString()).isEqualTo(email);

    assertThat(mvc.delete().uri("/api/session").cookie(session)).hasStatus(HttpStatus.NO_CONTENT);
    assertThat(currentAccount(session).isNull()).isTrue();
    assertThat(mvc.get().uri("/api/events").cookie(session)).hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void signsInAsADemoAccountOnlyWhileItHasTheDemoPassword() {
    signUp("northside@example.com", "password");
    signUp("lakeshore@example.com", "changed");

    MvcTestResult demo = postJson("/api/session/demo", "{\"email\":\"northside@example.com\"}");
    assertThat(json(demo).path("account").path("name").asString()).isEqualTo("Testers");

    for (String email : new String[] {"lakeshore@example.com", "summit@example.com", "a@b.co"}) {
      assertThat(postJson("/api/session/demo", "{\"email\":\"%s\"}".formatted(email)))
          .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
          .bodyJson()
          .isLenientlyEqualTo("{\"message\":\"This demo account is not available.\"}");
    }

    JsonNode config = json(mvc.get().uri("/api/config").exchange());
    assertThat(config.path("hasAccounts").asBoolean()).isTrue();
    assertThat(config.path("demoAccounts").size()).isEqualTo(2);
    assertThat(config.path("docuseal").path("configured").asBoolean()).isTrue();
  }

  @Test
  void refusesAnUnsafeRequestFromAnotherSite() {
    String login = "{\"email\":\"nobody@example.com\",\"password\":\"password\"}";

    assertThat(
            mvc.post()
                .uri("/api/session")
                .header("Sec-Fetch-Site", "cross-site")
                .contentType(MediaType.APPLICATION_JSON)
                .content(login))
        .hasStatus(HttpStatus.FORBIDDEN)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Forbidden\"}");
    assertThat(
            mvc.post()
                .uri("/api/session")
                .header("Sec-Fetch-Site", "same-origin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(login))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(mvc.get().uri("/api/health").header("Sec-Fetch-Site", "cross-site")).hasStatusOk();
  }

  /** Without {@code Sec-Fetch-Site} the origin is compared with where the request was sent. */
  @Test
  void comparesTheOriginWithTheHostOfTheRequest() {
    assertThat(loginFrom("https://demo.example.com/api/session", "https://evil.example.com"))
        .hasStatus(HttpStatus.FORBIDDEN);
    assertThat(loginFrom("https://demo.example.com/api/session", "https://demo.example.com:8443"))
        .hasStatus(HttpStatus.FORBIDDEN);
    assertThat(loginFrom("https://demo.example.com/api/session", "https://demo.example.com"))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    assertThat(loginFrom("http://localhost:8080/api/session", "http://localhost:8080"))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    // A proxy that ends TLS passes the request on over HTTP
    assertThat(loginFrom("http://demo.example.com/api/session", "https://demo.example.com"))
        .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
  }

  @Test
  void refusesAJsonBodyOverTheLimit() {
    assertThat(postJson("/api/session", OVERSIZED_JSON))
        .hasStatus(HttpStatus.CONTENT_TOO_LARGE)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Content Too Large\"}");
  }

  /** A chunked request declares no length, so the body is counted while it is read. */
  @Test
  void refusesAJsonBodyOverTheLimitThatDeclaresNoLength() {
    assertThat(
            mvc.perform(servletContext -> {
              MockHttpServletRequest request =
                  new MockHttpServletRequest(servletContext, "POST", "/api/session") {
                    @Override
                    public int getContentLength() {
                      return -1;
                    }

                    @Override
                    public long getContentLengthLong() {
                      return -1;
                    }
                  };
              request.setContentType(MediaType.APPLICATION_JSON_VALUE);
              request.setContent(OVERSIZED_JSON.getBytes(StandardCharsets.UTF_8));

              return request;
            }))
        .hasStatus(HttpStatus.CONTENT_TOO_LARGE)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Content Too Large\"}");
  }

  /** Spring MVC would store the parts of a multipart body before any handler asks for them. */
  @Test
  void refusesAMultipartBodyOutsideTheUploadRoutes() {
    assertThat(
            mvc.post()
                .uri("/api/webhooks/docuseal")
                .header("X-Webhook-Secret", WEBHOOK_SECRET)
                .contentType("multipart/form-data; boundary=x")
                .content("--x--"))
        .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Unsupported Media Type\"}");
  }

  @Test
  void servesTheAppForADeepLink() {
    assertThat(mvc.get().uri("/sign/abc/done").accept(MediaType.TEXT_HTML))
        .hasStatusOk()
        .bodyText()
        .contains("<div id=\"root\"");
  }

  @Test
  void answersNotFoundInsteadOfTheAppForAMissingFileOrApiPath() {
    assertThat(mvc.get().uri("/missing.js").accept(MediaType.ALL)).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(mvc.get().uri("/api/nothing").accept(MediaType.TEXT_HTML).cookie(signUp()))
        .hasStatus(HttpStatus.NOT_FOUND)
        .bodyJson()
        .isLenientlyEqualTo("{\"message\":\"Not Found\"}");
  }

  private JsonNode currentAccount(Cookie session) {
    return json(mvc.get().uri("/api/session").cookie(session).exchange()).path("account");
  }

  private MvcTestResult loginFrom(String uri, String origin) {
    return mvc.post()
        .uri(uri)
        .header("Origin", origin)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"email\":\"nobody@example.com\",\"password\":\"password\"}")
        .exchange();
  }
}
