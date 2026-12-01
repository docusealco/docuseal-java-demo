package com.docuseal.esignature.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.util.unit.DataSize;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.databind.json.JsonMapper;

/**
 * Limits the body of every API request to 1 MB, except on the routes that take uploads, which have
 * their own limits in {@code spring.servlet.multipart.*}. A declared length over the limit is
 * refused at once; a body without one (chunked) is counted while it is read, and {@link
 * ApiExceptionHandler} answers for the {@link RequestBodyTooLargeException}. A multipart body is
 * refused on any other route, because Spring MVC would store its parts before a handler reads it.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestBodyLimitFilter extends OncePerRequestFilter {

  private static final long MAX_BYTES = DataSize.ofMegabytes(1).toBytes();
  private static final List<PathPattern> UPLOADS =
      Stream.of("/api/templates", "/api/documents/upload", "/api/events/{id}/template")
          .map(PathPatternParser.defaultInstance::parse)
          .toList();

  private final JsonMapper jsonMapper;

  RequestBodyLimitFilter(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = request.getRequestURI().substring(request.getContextPath().length());

    return !path.startsWith("/api/")
        || (HttpMethod.POST.matches(request.getMethod())
            && UPLOADS.stream().anyMatch(upload -> upload.matches(PathContainer.parsePath(path))));
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (request.getContentLengthLong() > MAX_BYTES) {
      ApiError.write(jsonMapper, response, HttpStatus.CONTENT_TOO_LARGE);
      return;
    }
    if (StringUtils.startsWithIgnoreCase(request.getContentType(), "multipart/")) {
      ApiError.write(jsonMapper, response, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
      return;
    }
    chain.doFilter(new LimitedRequest(request), response);
  }

  private static class LimitedRequest extends HttpServletRequestWrapper {

    private ServletInputStream inputStream;

    LimitedRequest(HttpServletRequest request) {
      super(request);
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
      if (inputStream == null) {
        inputStream = new LimitedInputStream(super.getInputStream());
      }
      return inputStream;
    }
  }

  private static class LimitedInputStream extends ServletInputStream {

    private final ServletInputStream delegate;
    private long count;

    LimitedInputStream(ServletInputStream delegate) {
      this.delegate = delegate;
    }

    @Override
    public int read() throws IOException {
      int value = delegate.read();
      if (value != -1) {
        count(1);
      }
      return value;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
      int read = delegate.read(buffer, offset, length);
      if (read > 0) {
        count(read);
      }
      return read;
    }

    private void count(int read) throws IOException {
      count += read;
      if (count > MAX_BYTES) {
        throw new RequestBodyTooLargeException();
      }
    }

    @Override
    public boolean isFinished() {
      return delegate.isFinished();
    }

    @Override
    public boolean isReady() {
      return delegate.isReady();
    }

    @Override
    public void setReadListener(ReadListener listener) {
      delegate.setReadListener(listener);
    }
  }
}
