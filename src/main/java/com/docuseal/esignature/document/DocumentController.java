package com.docuseal.esignature.document;

import com.docuseal.esignature.document.DocumentService.DocumentDetail;
import com.docuseal.esignature.document.DocumentService.DocumentList;
import com.docuseal.esignature.document.InvitationRequest.MessageRequest;
import com.docuseal.esignature.document.InvitationRequest.SignerRequest;
import com.docuseal.esignature.security.AccountUser;
import com.docuseal.esignature.web.Downloads;
import com.docuseal.esignature.web.PdfUploads;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/api/documents")
class DocumentController {

  private final DocumentService documents;

  DocumentController(DocumentService documents) {
    this.documents = documents;
  }

  record DocumentRequest(
      @NotNull(message = "Please choose a template.") Long templateId,
      @NotEmpty(message = InvitationRequest.SIGNER_NAME_MESSAGE)
          List<@NotNull(message = InvitationRequest.SIGNER_NAME_MESSAGE) @Valid SignerRequest>
              signers,
      Boolean sendEmail,
      MessageRequest message) {

    InvitationRequest invitation() {
      return new InvitationRequest(signers, sendEmail, message);
    }
  }

  @GetMapping
  DocumentList list(
      @AuthenticationPrincipal AccountUser user,
      @RequestParam(defaultValue = "all") DocumentTab tab,
      @RequestParam(defaultValue = "1") @Positive int page) {
    return documents.list(user.id(), tab, page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  DocumentResponse create(
      @AuthenticationPrincipal AccountUser user, @Valid @RequestBody DocumentRequest document) {
    return documents.create(user.id(), document.templateId(), document.invitation());
  }

  @PostMapping("/upload")
  @ResponseStatus(HttpStatus.CREATED)
  DocumentResponse upload(
      @AuthenticationPrincipal AccountUser user, @Valid @ModelAttribute PdfUploads upload) {
    return documents.upload(user.id(), upload.pdfFiles());
  }

  @GetMapping("/{id}")
  DocumentDetail get(@AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return documents.get(user.id(), id);
  }

  @PostMapping("/{id}/send")
  DocumentResponse send(
      @AuthenticationPrincipal AccountUser user,
      @PathVariable long id,
      @Valid @RequestBody InvitationRequest invitation) {
    return documents.send(user.id(), id, invitation);
  }

  @PostMapping("/{id}/archive")
  DocumentResponse archive(@AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return documents.archive(user.id(), id);
  }

  @GetMapping("/{id}/download")
  ResponseEntity<StreamingResponseBody> download(
      @AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return Downloads.attachment(documents.download(user.id(), id));
  }

  @GetMapping("/{id}/audit-log")
  ResponseEntity<StreamingResponseBody> downloadAuditLog(
      @AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return Downloads.attachment(documents.downloadAuditLog(user.id(), id));
  }
}
