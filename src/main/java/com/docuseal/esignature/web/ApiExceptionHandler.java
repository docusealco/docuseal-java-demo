package com.docuseal.esignature.web;

import com.docuseal.esignature.docuseal.DocusealException;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.servlet.autoconfigure.MultipartProperties;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;

/** Turns every error into the {@link ApiError} shape of the contract. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  static final String SERVICE_ERROR = "We could not reach the document service. Please try again.";

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  private final MultipartProperties multipart;

  ApiExceptionHandler(MultipartProperties multipart) {
    this.multipart = multipart;
  }

  @ExceptionHandler(InvalidInputException.class)
  ResponseEntity<Object> handleValidation(InvalidInputException ex) {
    Map<String, List<String>> errors =
        ex.getField() == null ? null : Map.of(ex.getField(), List.of(ex.getMessage()));

    return unprocessable(new ApiError(ex.getMessage(), errors));
  }

  @ExceptionHandler(NotFoundException.class)
  ResponseEntity<Object> handleNotFound(NotFoundException ex) {
    return error(HttpStatus.NOT_FOUND, new ApiError(HttpStatus.NOT_FOUND.getReasonPhrase()));
  }

  @ExceptionHandler(DocusealException.class)
  ResponseEntity<Object> handleDocuseal(DocusealException ex) {
    log.error("DocuSeal request failed", ex);

    return error(HttpStatus.BAD_GATEWAY, new ApiError(SERVICE_ERROR));
  }

  @ExceptionHandler(BadGatewayException.class)
  ResponseEntity<Object> handleBadGateway(BadGatewayException ex) {
    return error(HttpStatus.BAD_GATEWAY, new ApiError(ex.getMessage()));
  }

  /** Two requests changed the same record; the second one is refused (see {@code @Version}). */
  @ExceptionHandler(OptimisticLockingFailureException.class)
  ResponseEntity<Object> handleConflict(OptimisticLockingFailureException ex) {
    return error(
        HttpStatus.CONFLICT,
        new ApiError("This record was changed in the meantime. Please reload and try again."));
  }

  @ExceptionHandler(MultipartException.class)
  ResponseEntity<Object> handleMultipart(MultipartException ex) {
    return unprocessable(uploadError("The upload could not be read."));
  }

  /** A failure after the response has started (a download the client aborted) has no answer. */
  @ExceptionHandler(Exception.class)
  ResponseEntity<Object> handleUnexpected(Exception ex, HttpServletResponse response) {
    if (response.isCommitted()) {
      log.debug("Request failed after the response was committed", ex);

      return null;
    }
    log.error("Request failed", ex);

    return error(
        HttpStatus.INTERNAL_SERVER_ERROR, new ApiError("Something went wrong. Please try again."));
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<String> fieldOrder = fieldOrder(ex.getBindingResult().getTarget());
    List<FieldError> fieldErrors =
        ex.getBindingResult().getFieldErrors().stream()
            .sorted(Comparator.comparingInt(error -> fieldOrder.indexOf(topLevel(error))))
            .toList();

    Map<String, Set<String>> messages = new LinkedHashMap<>();
    for (FieldError error : fieldErrors) {
      messages
          .computeIfAbsent(topLevel(error), field -> new LinkedHashSet<>())
          .add(error.getDefaultMessage());
    }

    Map<String, List<String>> errors = new LinkedHashMap<>();
    messages.forEach((field, fieldMessages) -> errors.put(field, List.copyOf(fieldMessages)));
    String message =
        fieldErrors.isEmpty()
            ? "The input is not valid."
            : fieldErrors.getFirst().getDefaultMessage();

    return unprocessable(new ApiError(message, errors));
  }

  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    if (ex.getMostSpecificCause() instanceof RequestBodyTooLargeException) {
      return error(
          HttpStatus.CONTENT_TOO_LARGE,
          new ApiError(HttpStatus.CONTENT_TOO_LARGE.getReasonPhrase()));
    }
    if (ex.getCause() instanceof MismatchedInputException mismatch
        && !mismatch.getPath().isEmpty()) {
      String field = mismatch.getPath().getFirst().getPropertyName();
      String message = "The value of \"" + field + "\" is not valid.";

      return unprocessable(new ApiError(message, Map.of(field, List.of(message))));
    }

    String message =
        ex.getCause() instanceof JacksonException
            ? "The request body is not valid JSON."
            : "The request body is missing.";

    return error(HttpStatus.BAD_REQUEST, new ApiError(message));
  }

  @Override
  protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
      MaxUploadSizeExceededException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    return unprocessable(
        uploadError(
            "The upload is too large. Files can be up to "
                + multipart.getMaxFileSize().toMegabytes()
                + " MB each."));
  }

  /** Every other Spring MVC exception keeps its status and gets the error shape of the API. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex,
      Object body,
      HttpHeaders headers,
      HttpStatusCode statusCode,
      WebRequest request) {
    if (request instanceof ServletWebRequest servletRequest
        && servletRequest.getResponse() != null
        && servletRequest.getResponse().isCommitted()) {
      return null;
    }
    String message =
        ex instanceof ResponseStatusException status && status.getReason() != null
            ? status.getReason()
            : HttpStatus.valueOf(statusCode.value()).getReasonPhrase();

    return ResponseEntity.status(statusCode)
        .headers(headers)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new ApiError(message));
  }

  private static ResponseEntity<Object> unprocessable(ApiError body) {
    return error(HttpStatus.UNPROCESSABLE_CONTENT, body);
  }

  /** The content type is set explicitly so that the error is JSON whatever the request accepts. */
  private static ResponseEntity<Object> error(HttpStatus status, ApiError body) {
    return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
  }

  private static ApiError uploadError(String message) {
    return new ApiError(message, Map.of("files", List.of(message)));
  }

  /** {@code signers[0].name} is reported as {@code signers}, as one message for the form. */
  private static String topLevel(FieldError error) {
    return error.getField().split("[.\\[]", 2)[0];
  }

  /**
   * Bean Validation reports violations in no particular order. The form shows the first message, so
   * the errors are put in the order the request record declares its components.
   */
  private static List<String> fieldOrder(Object target) {
    if (target == null || !target.getClass().isRecord()) {
      return List.of();
    }
    return Arrays.stream(target.getClass().getRecordComponents())
        .map(RecordComponent::getName)
        .toList();
  }
}
