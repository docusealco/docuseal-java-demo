package com.docuseal.esignature.security;

import com.docuseal.esignature.web.ApiError;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import tools.jackson.databind.json.JsonMapper;

/**
 * Session-based authentication for the JSON API. Signing in happens in {@link SessionLogin}, called
 * by the controllers; signing out is Spring Security's logout on {@code DELETE /api/session}.
 * Everything under {@code /api} needs a signed-in account unless it is listed as public here.
 *
 * <p>The API is called only by the single-page app served from the same origin, which sends no CSRF
 * token, so Spring Security's token check is off. Cross-site requests are refused by {@link
 * CrossSiteRequestFilter} instead, on top of the {@code SameSite=Lax} session cookie.
 */
@Configuration
class SecurityConfiguration {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      SecurityContextRepository securityContextRepository,
      JsonMapper jsonMapper) {
    http.csrf(AbstractHttpConfigurer::disable)
        .addFilterBefore(new CrossSiteRequestFilter(jsonMapper), LogoutFilter.class)
        .requestCache(AbstractHttpConfigurer::disable)
        .securityContext(context -> context.securityContextRepository(securityContextRepository))
        .authorizeHttpRequests(requests ->
            requests
                .requestMatchers(
                    "/api/health",
                    "/api/config",
                    "/api/session",
                    "/api/session/demo",
                    "/api/public/**",
                    "/api/webhooks/**")
                .permitAll()
                .requestMatchers(HttpMethod.POST, "/api/accounts")
                .permitAll()
                .requestMatchers("/api/**")
                .authenticated()
                .anyRequest()
                .permitAll())
        .exceptionHandling(
            handling -> handling.authenticationEntryPoint(unauthorizedEntryPoint(jsonMapper)))
        .logout(logout ->
            logout
                .logoutRequestMatcher(
                    PathPatternRequestMatcher.withDefaults()
                        .matcher(HttpMethod.DELETE, "/api/session"))
                .logoutSuccessHandler(
                    new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));

    return http.build();
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }

  @Bean
  AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) {
    return configuration.getAuthenticationManager();
  }

  @Bean
  SecurityContextRepository securityContextRepository() {
    return new HttpSessionSecurityContextRepository();
  }

  @Bean
  SessionAuthenticationStrategy sessionAuthenticationStrategy() {
    return new ChangeSessionIdAuthenticationStrategy();
  }

  private static AuthenticationEntryPoint unauthorizedEntryPoint(JsonMapper jsonMapper) {
    return (request, response, exception) ->
        ApiError.write(jsonMapper, response, HttpStatus.UNAUTHORIZED);
  }
}
