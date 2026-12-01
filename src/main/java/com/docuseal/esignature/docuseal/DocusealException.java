package com.docuseal.esignature.docuseal;

import org.springframework.http.HttpStatusCode;

/** A DocuSeal request failed, or DocuSeal is not configured. */
public class DocusealException extends RuntimeException {

  private final HttpStatusCode statusCode;
  private final String responseBody;

  public DocusealException(String message) {
    this(message, null);
  }

  public DocusealException(String message, Throwable cause) {
    super(message, cause);
    this.statusCode = null;
    this.responseBody = "";
  }

  /** DocuSeal answered with an error status. */
  public DocusealException(HttpStatusCode statusCode, String responseBody) {
    super(statusCode + " " + responseBody);
    this.statusCode = statusCode;
    this.responseBody = responseBody;
  }

  /** The status DocuSeal answered with, or null when there was no answer. */
  public HttpStatusCode getStatusCode() {
    return statusCode;
  }

  public String getResponseBody() {
    return responseBody;
  }
}
