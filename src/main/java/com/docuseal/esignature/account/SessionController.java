package com.docuseal.esignature.account;

import com.docuseal.esignature.security.AccountUser;
import com.docuseal.esignature.security.SessionLogin;
import com.docuseal.esignature.web.InvalidInputException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Signing out is handled by Spring Security's logout filter on {@code DELETE /api/session}. */
@RestController
@RequestMapping("/api/session")
class SessionController {

  private final AccountRepository accounts;
  private final SessionLogin sessionLogin;

  SessionController(AccountRepository accounts, SessionLogin sessionLogin) {
    this.accounts = accounts;
    this.sessionLogin = sessionLogin;
  }

  record SessionResponse(AccountResponse account) {}

  record LoginRequest(String email, String password) {

    LoginRequest {
      email = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
      password = password == null ? "" : password;
    }
  }

  record DemoLoginRequest(String email) {}

  @GetMapping
  SessionResponse current(@AuthenticationPrincipal AccountUser user) {
    return new SessionResponse(
        user == null ? null : accounts.findById(user.id()).map(AccountResponse::from).orElse(null));
  }

  @PostMapping
  SessionResponse login(
      @RequestBody LoginRequest login, HttpServletRequest request, HttpServletResponse response) {
    try {
      return new SessionResponse(
          AccountResponse.from(
              sessionLogin.signIn(login.email(), login.password(), request, response)));
    } catch (BadCredentialsException e) {
      throw new InvalidInputException("The email or password is incorrect.");
    }
  }

  /** A demo account is signed in with the demo password, so it works only for a seeded one. */
  @PostMapping("/demo")
  SessionResponse loginAsDemo(
      @RequestBody DemoLoginRequest login,
      HttpServletRequest request,
      HttpServletResponse response) {
    try {
      if (!DemoAccount.EMAILS.contains(login.email())) {
        throw new InvalidInputException("This demo account is not available.");
      }
      return new SessionResponse(
          AccountResponse.from(
              sessionLogin.signIn(login.email(), DemoAccount.PASSWORD, request, response)));
    } catch (BadCredentialsException e) {
      throw new InvalidInputException("This demo account is not available.");
    }
  }
}
