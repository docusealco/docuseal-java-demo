package com.docuseal.esignature.document;

import com.docuseal.esignature.web.EmailAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import org.springframework.util.StringUtils;

/** The signers of a document and how they are invited. */
public record InvitationRequest(
    @NotEmpty(message = SIGNER_NAME_MESSAGE)
        List<@NotNull(message = SIGNER_NAME_MESSAGE) @Valid SignerRequest> signers,
    Boolean sendEmail,
    MessageRequest message) {

  static final String SIGNER_NAME_MESSAGE = "Please enter a name for every signer.";

  public record SignerRequest(
      @Size(max = 255, message = "A party name can be up to 255 characters long.") String role,
      @NotBlank(message = SIGNER_NAME_MESSAGE)
          @Size(max = 255, message = "A signer name can be up to 255 characters long.")
          String name,
      @EmailAddress String email) {

    public SignerRequest {
      role = StringUtils.hasText(role) ? role.strip() : null;
      name = name == null ? null : name.strip();
      email = StringUtils.hasText(email) ? email.strip().toLowerCase(Locale.ROOT) : null;
    }
  }

  public record MessageRequest(String subject, String body) {

    public MessageRequest {
      subject = StringUtils.hasText(subject) ? subject.strip() : null;
      body = StringUtils.hasText(body) ? body.strip() : null;
    }
  }
}
