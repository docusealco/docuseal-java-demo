package com.docuseal.esignature.template;

import com.docuseal.esignature.account.Account;
import com.docuseal.esignature.account.AccountRepository;
import com.docuseal.esignature.docuseal.DocusealClient;
import com.docuseal.esignature.docuseal.DocusealClient.PdfFile;
import com.docuseal.esignature.docuseal.DocusealClient.TemplateResult;
import com.docuseal.esignature.docuseal.DocusealException;
import com.docuseal.esignature.event.EventRepository;
import com.docuseal.esignature.web.NotFoundException;
import com.docuseal.esignature.web.Pages;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/** Calls DocuSeal outside the database transactions, as {@code DocumentService} describes. */
@Service
public class TemplateService {

  private static final Logger log = LoggerFactory.getLogger(TemplateService.class);

  private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

  private final TemplateRepository templates;
  private final AccountRepository accounts;
  private final EventRepository events;
  private final DocusealClient docuseal;
  private final TransactionTemplate transaction;
  private final Clock clock;

  TemplateService(
      TemplateRepository templates,
      AccountRepository accounts,
      EventRepository events,
      DocusealClient docuseal,
      TransactionTemplate transaction,
      Clock clock) {
    this.templates = templates;
    this.accounts = accounts;
    this.events = events;
    this.docuseal = docuseal;
    this.transaction = transaction;
    this.clock = clock;
  }

  public record ArchiveCounts(long active, long archived) {}

  record TemplateList(
      List<TemplateResponse> data, int page, boolean hasNextPage, ArchiveCounts counts) {}

  record TemplateDetail(@JsonUnwrapped TemplateResponse template, String builderToken) {}

  record TemplatePreview(TemplateResponse template, String role, String token) {}

  @Transactional(readOnly = true)
  TemplateList list(Long accountId, boolean archived, int page) {
    Pageable pageable = Pages.of(page, NEWEST_FIRST);
    Slice<Template> slice =
        archived
            ? templates.findByAccountIdAndReusableTrueAndArchivedAtIsNotNull(accountId, pageable)
            : templates.findByAccountIdAndReusableTrueAndArchivedAtIsNull(accountId, pageable);

    return new TemplateList(
        slice.map(TemplateResponse::from).getContent(),
        page,
        slice.hasNext(),
        new ArchiveCounts(
            templates.countByAccountIdAndReusableTrueAndArchivedAtIsNull(accountId),
            templates.countByAccountIdAndReusableTrueAndArchivedAtIsNotNull(accountId)));
  }

  TemplateResponse create(Long accountId, List<PdfFile> files, String name) {
    Template template = upload(accountId, files, name, true);

    try {
      return TemplateResponse.from(templates.save(template));
    } catch (RuntimeException e) {
      discard(template);
      throw e;
    }
  }

  /**
   * Uploads the PDFs to DocuSeal as a new template. It is not stored yet: the caller saves it in
   * one transaction with the records that belong to it, and calls {@link #discard} when that fails.
   *
   * @param name the template name, or null to use the name of the first file
   */
  public Template upload(Long accountId, List<PdfFile> files, String name, boolean reusable) {
    Account account = accounts.findById(accountId).orElseThrow(NotFoundException::new);
    String templateName =
        name != null ? name : StringUtils.stripFilenameExtension(files.getFirst().filename());
    UUID externalId = UUID.randomUUID();

    TemplateResult result =
        docuseal.createTemplateFromPdf(templateName, account.getName(), externalId, files);

    return new Template(
        account, templateName, result.id(), result.slug(), externalId, reusable, result.roles());
  }

  /**
   * Archives in DocuSeal an uploaded template that could not be stored. Best effort: the failure
   * that led here matters more than this one.
   */
  public void discard(Template template) {
    try {
      docuseal.archiveTemplate(template.getDocusealId());
    } catch (DocusealException e) {
      log.warn("Could not archive the unused template {}", template.getDocusealId(), e);
    }
  }

  TemplateDetail get(Long accountId, Long id) {
    Template template = findActive(accountId, id);

    return new TemplateDetail(
        TemplateResponse.from(template, rolesOf(template)), builderToken(template));
  }

  @Transactional
  TemplateResponse update(Long accountId, Long id, String name, List<String> roles) {
    Template template = findActive(accountId, id);
    template.setName(name);
    template.setRoles(roles);

    return TemplateResponse.from(template);
  }

  TemplatePreview preview(Long accountId, Long id, String requestedRole) {
    Template template = findActive(accountId, id);
    List<String> roles = rolesOf(template);
    String role =
        roles.contains(requestedRole) ? requestedRole : roles.stream().findFirst().orElse("");

    return new TemplatePreview(
        TemplateResponse.from(template, roles),
        role,
        docuseal.templatePreviewToken(template.getSlug(), role));
  }

  TemplateResponse archive(Long accountId, Long id) {
    Template template =
        templates.findByIdAndAccountId(id, accountId).orElseThrow(NotFoundException::new);

    if (template.isArchived()) {
      return TemplateResponse.from(template);
    }
    docuseal.archiveTemplate(template.getDocusealId());

    return transaction.execute(status -> {
      Template current =
          templates.findByIdAndAccountId(id, accountId).orElseThrow(NotFoundException::new);
      events.detachTemplate(id);

      if (!current.isArchived()) {
        current.setArchivedAt(clock.instant());
      }
      return TemplateResponse.from(current);
    });
  }

  /** The party names stored with the template, or asked from DocuSeal when none are stored. */
  public List<String> rolesOf(Template template) {
    return template.getRoles().isEmpty()
        ? docuseal.getTemplateRoles(template.getDocusealId())
        : template.getRoles();
  }

  /**
   * @param template a template loaded with its account
   */
  public String builderToken(Template template) {
    return docuseal.builderToken(template.getAccount().getEmail(), template.getDocusealId());
  }

  private Template findActive(Long accountId, Long id) {
    return templates
        .findByIdAndAccountIdAndArchivedAtIsNull(id, accountId)
        .orElseThrow(NotFoundException::new);
  }
}
