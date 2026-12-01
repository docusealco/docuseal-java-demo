package com.docuseal.esignature.template;

import com.docuseal.esignature.security.AccountUser;
import com.docuseal.esignature.template.TemplateService.TemplateDetail;
import com.docuseal.esignature.template.TemplateService.TemplateList;
import com.docuseal.esignature.template.TemplateService.TemplatePreview;
import com.docuseal.esignature.web.PdfUploads;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/templates")
class TemplateController {

  private final TemplateService templates;

  TemplateController(TemplateService templates) {
    this.templates = templates;
  }

  record TemplateRequest(
      @NotBlank(message = "Please enter the template name.")
          @Size(max = 255, message = "The template name can be up to 255 characters long.")
          String name,
      @NotNull(message = "Please list the parties of the template.") List<String> roles) {

    TemplateRequest {
      name = name == null ? null : name.strip();
      roles =
          roles == null
              ? null
              : roles.stream().filter(StringUtils::hasText).map(String::strip).toList();
    }
  }

  @GetMapping
  TemplateList list(
      @AuthenticationPrincipal AccountUser user,
      @RequestParam(defaultValue = "false") boolean archived,
      @RequestParam(defaultValue = "1") @Positive int page) {
    return templates.list(user.id(), archived, page);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  TemplateResponse create(
      @AuthenticationPrincipal AccountUser user, @Valid @ModelAttribute PdfUploads upload) {
    return templates.create(user.id(), upload.pdfFiles(), upload.name());
  }

  @GetMapping("/{id}")
  TemplateDetail get(@AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return templates.get(user.id(), id);
  }

  @PatchMapping("/{id}")
  TemplateResponse update(
      @AuthenticationPrincipal AccountUser user,
      @PathVariable long id,
      @Valid @RequestBody TemplateRequest template) {
    return templates.update(user.id(), id, template.name(), template.roles());
  }

  @GetMapping("/{id}/preview")
  TemplatePreview preview(
      @AuthenticationPrincipal AccountUser user,
      @PathVariable long id,
      @RequestParam(required = false) String role) {
    return templates.preview(user.id(), id, role);
  }

  @PostMapping("/{id}/archive")
  TemplateResponse archive(@AuthenticationPrincipal AccountUser user, @PathVariable long id) {
    return templates.archive(user.id(), id);
  }
}
