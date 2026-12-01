package com.docuseal.esignature.security;

import com.docuseal.esignature.web.ApiError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Refuses a state-changing request that a browser sends from another site, which is what protects
 * the session cookie instead of a CSRF token. Browsers say where a request comes from in {@code
 * Sec-Fetch-Site}; for one that does not, {@code Origin} is compared with the host and port the
 * request was sent to, which behind a proxy come from the forwarded headers (see {@code
 * server.forward-headers-strategy}). A request with neither header does not come from a browser
 * (the DocuSeal webhook) and passes.
 */
class CrossSiteRequestFilter extends OncePerRequestFilter {

  private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");
  private static final Set<String> SAME_SITE_VALUES = Set.of("same-origin", "none");
  private static final Set<Integer> DEFAULT_PORTS = Set.of(80, 443);

  private final JsonMapper jsonMapper;

  CrossSiteRequestFilter(JsonMapper jsonMapper) {
    this.jsonMapper = jsonMapper;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (!SAFE_METHODS.contains(request.getMethod()) && isCrossSite(request)) {
      ApiError.write(jsonMapper, response, HttpStatus.FORBIDDEN);
      return;
    }
    chain.doFilter(request, response);
  }

  private static boolean isCrossSite(HttpServletRequest request) {
    String fetchSite = request.getHeader("Sec-Fetch-Site");
    if (fetchSite != null) {
      return !SAME_SITE_VALUES.contains(fetchSite);
    }

    String origin = request.getHeader(HttpHeaders.ORIGIN);
    if (origin == null) {
      return false;
    }
    try {
      URI uri = URI.create(origin);

      return uri.getHost() == null
          || !uri.getHost().equalsIgnoreCase(request.getServerName())
          || !samePort(uri.getPort(), request.getServerPort());
    } catch (IllegalArgumentException e) {
      return true;
    }
  }

  /**
   * An origin without a port uses the default one of its scheme. The scheme the server sees can
   * differ from the browser's when a proxy ends TLS, so either default port matches.
   */
  private static boolean samePort(int originPort, int serverPort) {
    return originPort == -1 ? DEFAULT_PORTS.contains(serverPort) : originPort == serverPort;
  }
}
