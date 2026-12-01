package com.docuseal.esignature.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/**
 * Signs an account in for the current browser with its email and password: the session id changes,
 * everything else in the session (the registrations this browser made) is kept, and the
 * authentication is stored in it.
 */
@Component
public class SessionLogin {

  private final SecurityContextHolderStrategy securityContextHolderStrategy =
      SecurityContextHolder.getContextHolderStrategy();
  private final AuthenticationManager authenticationManager;
  private final SessionAuthenticationStrategy sessionStrategy;
  private final SecurityContextRepository securityContextRepository;

  SessionLogin(
      AuthenticationManager authenticationManager,
      SessionAuthenticationStrategy sessionStrategy,
      SecurityContextRepository securityContextRepository) {
    this.authenticationManager = authenticationManager;
    this.sessionStrategy = sessionStrategy;
    this.securityContextRepository = securityContextRepository;
  }

  /**
   * @throws BadCredentialsException when the email or the password is wrong
   */
  public AccountUser signIn(
      String email, String password, HttpServletRequest request, HttpServletResponse response) {
    Authentication authentication =
        authenticationManager.authenticate(
            UsernamePasswordAuthenticationToken.unauthenticated(email, password));

    sessionStrategy.onAuthentication(authentication, request, response);

    SecurityContext context = securityContextHolderStrategy.createEmptyContext();
    context.setAuthentication(authentication);
    securityContextHolderStrategy.setContext(context);
    securityContextRepository.saveContext(context, request, response);

    return (AccountUser) authentication.getPrincipal();
  }
}
