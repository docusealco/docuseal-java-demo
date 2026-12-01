package com.docuseal.esignature.account;

import com.docuseal.esignature.account.SessionController.SessionResponse;
import com.docuseal.esignature.security.SessionLogin;
import com.docuseal.esignature.web.EmailAddress;
import com.docuseal.esignature.web.InvalidInputException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts")
class AccountController {

  private static final String NAME_MESSAGE = "Please enter the organization name.";
  private static final String NAME_LENGTH_MESSAGE =
      "The organization name can be up to 255 characters long.";
  private static final String PASSWORD_MESSAGE = "The password must be at least 6 characters long.";
  private static final int MAX_PASSWORD_BYTES = 72;
  private static final String PASSWORD_LENGTH_MESSAGE =
      "The password can be up to 72 characters long.";

  private final AccountRepository accounts;
  private final PasswordEncoder passwordEncoder;
  private final SessionLogin sessionLogin;

  AccountController(
      AccountRepository accounts, PasswordEncoder passwordEncoder, SessionLogin sessionLogin) {
    this.accounts = accounts;
    this.passwordEncoder = passwordEncoder;
    this.sessionLogin = sessionLogin;
  }

  /** BCrypt reads at most 72 bytes of a password, so a longer one is refused. */
  record SignupRequest(
      @NotBlank(message = NAME_MESSAGE) @Size(max = 255, message = NAME_LENGTH_MESSAGE) String name,
      @NotBlank(message = EmailAddress.MESSAGE) @EmailAddress String email,
      @NotNull(message = PASSWORD_MESSAGE)
          @Size(min = 6, message = PASSWORD_MESSAGE)
          @Size(max = MAX_PASSWORD_BYTES, message = PASSWORD_LENGTH_MESSAGE)
          String password) {

    SignupRequest {
      name = name == null ? null : name.strip();
      email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  SessionResponse signup(
      @Valid @RequestBody SignupRequest signup,
      HttpServletRequest request,
      HttpServletResponse response) {
    if (signup.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
      throw new InvalidInputException(PASSWORD_LENGTH_MESSAGE, "password");
    }
    try {
      accounts.saveAndFlush(
          new Account(signup.name(), signup.email(), passwordEncoder.encode(signup.password())));
    } catch (DataIntegrityViolationException e) {
      throw new InvalidInputException("An account with this email already exists.", "email");
    }

    return new SessionResponse(
        AccountResponse.from(
            sessionLogin.signIn(signup.email(), signup.password(), request, response)));
  }
}
