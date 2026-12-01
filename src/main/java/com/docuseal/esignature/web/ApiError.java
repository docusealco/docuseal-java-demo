package com.docuseal.esignature.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * The one error shape of the API: a sentence for the user and, for form input, messages per field.
 */
public record ApiError(
    String message, @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, List<String>> errors) {

  public ApiError(String message) {
    this(message, null);
  }

  /** Answers from a servlet filter, where no controller advice applies. */
  public static void write(JsonMapper jsonMapper, HttpServletResponse response, HttpStatus status)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    jsonMapper.writeValue(response.getOutputStream(), new ApiError(status.getReasonPhrase()));
  }
}
