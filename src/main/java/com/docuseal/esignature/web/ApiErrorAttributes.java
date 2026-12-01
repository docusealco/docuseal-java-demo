package com.docuseal.esignature.web;

import java.util.Map;
import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.webmvc.error.DefaultErrorAttributes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.WebRequest;

/**
 * Errors that never reach a controller (a request the firewall rejects, a container error) are
 * rendered by Spring Boot's error controller; this gives them the {@link ApiError} shape too.
 */
@Component
class ApiErrorAttributes extends DefaultErrorAttributes {

  @Override
  public Map<String, Object> getErrorAttributes(WebRequest request, ErrorAttributeOptions options) {
    Object status = super.getErrorAttributes(request, options).get("status");
    HttpStatus resolved =
        status instanceof Integer code
            ? HttpStatus.resolve(code)
            : HttpStatus.INTERNAL_SERVER_ERROR;

    return Map.of(
        "message",
        (resolved == null ? HttpStatus.INTERNAL_SERVER_ERROR : resolved).getReasonPhrase());
  }
}
