package com.docuseal.esignature.web;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.web.servlet.resource.ResourceResolverChain;

/**
 * The single-page app is packaged from {@code client/dist} into {@code static/} at build time, so
 * Spring Boot serves it as static content. This adds what a single-page app needs on top: a long
 * cache for the hashed assets, and {@code index.html} for any other path outside {@code /api} that
 * a browser navigates to, which it does asking for {@code text/html}.
 */
@Configuration
class SpaConfiguration implements WebMvcConfigurer {

  private static final Logger log = LoggerFactory.getLogger(SpaConfiguration.class);
  private static final String STATIC = "classpath:/static/";

  SpaConfiguration() {
    if (!new ClassPathResource("static/index.html").exists()) {
      log.warn("The single-page app is not packaged, so only the API is served. Build client/.");
    }
  }

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    registry
        .addResourceHandler("/assets/**")
        .addResourceLocations(STATIC + "assets/")
        .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());

    registry
        .addResourceHandler("/**")
        .addResourceLocations(STATIC)
        .setCacheControl(CacheControl.noCache())
        // Not cached: the answer for a path depends on what the request accepts
        .resourceChain(false)
        .addResolver(new IndexFallbackResolver());
  }

  private static class IndexFallbackResolver extends PathResourceResolver {

    @Override
    protected Resource resolveResourceInternal(
        HttpServletRequest request,
        String requestPath,
        List<? extends Resource> locations,
        ResourceResolverChain chain) {
      Resource resource = super.resolveResourceInternal(request, requestPath, locations, chain);

      if (resource != null || request == null || isApi(requestPath) || !acceptsHtml(request)) {
        return resource;
      }
      return super.resolveResourceInternal(request, "index.html", locations, chain);
    }

    private static boolean isApi(String path) {
      return path.equals("api") || path.startsWith("api/");
    }

    private static boolean acceptsHtml(HttpServletRequest request) {
      String accept = request.getHeader(HttpHeaders.ACCEPT);

      return accept != null
          && MediaType.parseMediaTypes(accept).stream()
              .anyMatch(MediaType.TEXT_HTML::equalsTypeAndSubtype);
    }
  }
}
