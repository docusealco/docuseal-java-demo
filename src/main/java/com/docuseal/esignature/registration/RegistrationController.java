package com.docuseal.esignature.registration;

import com.docuseal.esignature.registration.RegistrationService.PublicEvent;
import com.docuseal.esignature.registration.RegistrationService.PublicSubmitter;
import com.docuseal.esignature.registration.RegistrationService.Registered;
import com.docuseal.esignature.registration.RegistrationService.Registration;
import com.docuseal.esignature.web.Downloads;
import com.docuseal.esignature.web.EmailAddress;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * The registrations a browser made are remembered in its session as event id to signing slug, so
 * that coming back to the registration page shows "You registered as ...".
 */
@RestController
@RequestMapping("/api/public")
class RegistrationController {

  private static final String REGISTRATIONS = "registrations";

  private final RegistrationService registrations;

  RegistrationController(RegistrationService registrations) {
    this.registrations = registrations;
  }

  record RegistrationRequest(
      @NotBlank(message = "Please enter your full name.")
          @Size(max = 255, message = "The name can be up to 255 characters long.")
          String name,
      @NotBlank(message = EmailAddress.MESSAGE) @EmailAddress String email) {

    RegistrationRequest {
      name = name == null ? null : name.strip();
      email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
  }

  @GetMapping("/events/{slug}")
  PublicEvent event(
      @PathVariable String slug,
      @SessionAttribute(name = REGISTRATIONS, required = false) Map<Long, String> remembered) {
    return registrations.event(slug, remembered == null ? Map.of() : remembered);
  }

  @PostMapping("/events/{slug}/registrations")
  @ResponseStatus(HttpStatus.CREATED)
  Registration register(
      @PathVariable String slug,
      @Valid @RequestBody RegistrationRequest registration,
      @SessionAttribute(name = REGISTRATIONS, required = false) Map<Long, String> remembered,
      HttpServletRequest request) {
    Registered registered = registrations.register(slug, registration.name(), registration.email());

    Map<Long, String> updated = new HashMap<>(remembered == null ? Map.of() : remembered);
    updated.put(registered.eventId(), registered.registration().signingSlug());
    request.getSession().setAttribute(REGISTRATIONS, updated);

    return registered.registration();
  }

  @GetMapping("/submitters/{slug}")
  PublicSubmitter submitter(@PathVariable String slug) {
    return registrations.submitter(slug);
  }

  @GetMapping("/submitters/{slug}/download")
  ResponseEntity<StreamingResponseBody> downloadSignedCopy(@PathVariable String slug) {
    return Downloads.attachment(registrations.downloadSignedCopy(slug));
  }
}
