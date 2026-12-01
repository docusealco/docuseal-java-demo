package com.docuseal.esignature.document;

import com.docuseal.esignature.docuseal.DocusealClient;
import com.docuseal.esignature.docuseal.DocusealClient.Message;
import com.docuseal.esignature.docuseal.DocusealClient.PdfFile;
import com.docuseal.esignature.docuseal.DocusealClient.RemoteFile;
import com.docuseal.esignature.docuseal.DocusealClient.Signer;
import com.docuseal.esignature.docuseal.TemplateWithoutFieldsException;
import com.docuseal.esignature.template.Template;
import com.docuseal.esignature.template.TemplateRepository;
import com.docuseal.esignature.template.TemplateService;
import com.docuseal.esignature.web.InvalidInputException;
import com.docuseal.esignature.web.NotFoundException;
import com.docuseal.esignature.web.Pages;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Methods that only use the database are {@code @Transactional}. A method that calls DocuSeal is
 * not, so that a slow answer does not hold a connection: it calls DocuSeal first and then writes
 * everything in one short transaction, which reads again the record it depends on. When that
 * transaction fails, what DocuSeal has just created is archived there, because no record points at
 * it. {@code EventService}, {@code TemplateService} and {@code RegistrationService} work the same
 * way.
 */
@Service
public class DocumentService {

  private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

  private final DocumentRepository documents;
  private final SubmissionRepository submissions;
  private final TemplateRepository templates;
  private final TemplateService templateService;
  private final SubmissionService submissionService;
  private final DocusealClient docuseal;
  private final TransactionTemplate transaction;
  private final Clock clock;

  DocumentService(
      DocumentRepository documents,
      SubmissionRepository submissions,
      TemplateRepository templates,
      TemplateService templateService,
      SubmissionService submissionService,
      DocusealClient docuseal,
      TransactionTemplate transaction,
      Clock clock) {
    this.documents = documents;
    this.submissions = submissions;
    this.templates = templates;
    this.templateService = templateService;
    this.submissionService = submissionService;
    this.docuseal = docuseal;
    this.transaction = transaction;
    this.clock = clock;
  }

  record DocumentList(
      List<DocumentResponse> data, int page, boolean hasNextPage, DocumentCounts counts) {}

  record DocumentDetail(
      @JsonUnwrapped DocumentResponse document, String builderToken, String previewToken) {}

  @Transactional(readOnly = true)
  DocumentList list(Long accountId, DocumentTab tab, int page) {
    Pageable pageable = Pages.of(page, NEWEST_FIRST);
    Slice<Document> slice =
        switch (tab) {
          case REGISTRATIONS ->
              documents.findByAccountIdAndArchivedAtIsNullAndAttendeeIsNotNull(accountId, pageable);
          case ONE_OFF ->
              documents.findByAccountIdAndArchivedAtIsNullAndAttendeeIsNull(accountId, pageable);
          case ARCHIVED -> documents.findByAccountIdAndArchivedAtIsNotNull(accountId, pageable);
          case ALL -> documents.findByAccountIdAndArchivedAtIsNull(accountId, pageable);
        };

    return new DocumentList(
        slice.map(DocumentResponse::from).getContent(),
        page,
        slice.hasNext(),
        documents.countByTab(accountId));
  }

  DocumentResponse create(Long accountId, Long templateId, InvitationRequest invitation) {
    Template template =
        templates
            .findByIdAndAccountIdAndArchivedAtIsNull(templateId, accountId)
            .orElseThrow(() ->
                new InvalidInputException("Please choose one of your templates.", "templateId"));
    Submission submission = invite(template, invitation);

    try {
      return transaction.execute(status -> {
        if (!templates.existsByIdAndArchivedAtIsNull(templateId)) {
          throw new InvalidInputException("Please choose one of your templates.", "templateId");
        }
        submissions.save(submission);

        return DocumentResponse.from(
            documents.save(new Document(template.getAccount(), template, submission, null)));
      });
    } catch (RuntimeException e) {
      submissionService.discard(submission);
      throw e;
    }
  }

  /** A draft gets its own template that is not listed among the reusable ones. */
  DocumentResponse upload(Long accountId, List<PdfFile> files) {
    Template template = templateService.upload(accountId, files, null, false);

    try {
      return transaction.execute(status -> {
        templates.save(template);

        return DocumentResponse.from(
            documents.save(new Document(template.getAccount(), template, null, null)));
      });
    } catch (RuntimeException e) {
      templateService.discard(template);
      throw e;
    }
  }

  DocumentDetail get(Long accountId, Long id) {
    Document document = find(accountId, id);
    Template template = document.getTemplate();
    Optional<Submitter> firstSigner =
        Optional.ofNullable(document.getSubmission())
            .flatMap(submission -> submission.getSubmitters().stream().findFirst());

    return new DocumentDetail(
        DocumentResponse.from(
            document, document.isDraft() ? templateService.rolesOf(template) : template.getRoles()),
        document.isDraft() ? templateService.builderToken(template) : null,
        firstSigner.map(signer -> docuseal.documentPreviewToken(signer.getSlug())).orElse(null));
  }

  DocumentResponse send(Long accountId, Long id, InvitationRequest invitation) {
    Submission submission = invite(findDraft(accountId, id).getTemplate(), invitation);

    try {
      return transaction.execute(status -> {
        Document document = findDraft(accountId, id);
        document.setSubmission(submissions.save(submission));

        return DocumentResponse.from(document);
      });
    } catch (RuntimeException e) {
      // For example, another request sent this draft in the meantime
      submissionService.discard(submission);
      throw e;
    }
  }

  DocumentResponse archive(Long accountId, Long id) {
    Document document = find(accountId, id);

    if (document.isArchived()) {
      return DocumentResponse.from(document);
    }
    if (document.getSubmission() != null) {
      docuseal.archiveSubmission(document.getSubmission().getDocusealId());
    }
    return transaction.execute(status -> {
      Document current = find(accountId, id);

      if (!current.isArchived()) {
        current.setArchivedAt(clock.instant());
      }
      return DocumentResponse.from(current);
    });
  }

  RemoteFile download(Long accountId, Long id) {
    return docuseal
        .getSignedDocumentUrl(sentSubmission(accountId, id).getDocusealId())
        .map(docuseal::download)
        .orElseThrow(NotFoundException::new);
  }

  RemoteFile downloadAuditLog(Long accountId, Long id) {
    return docuseal
        .getAuditLogUrl(sentSubmission(accountId, id).getDocusealId())
        .map(docuseal::download)
        .orElseThrow(NotFoundException::new);
  }

  private Submission invite(Template template, InvitationRequest invitation) {
    List<Signer> signers =
        invitation.signers().stream()
            .map(signer -> new Signer(signer.name(), signer.email(), signer.role()))
            .toList();
    Message message =
        Optional.ofNullable(invitation.message())
            .filter(request -> request.subject() != null || request.body() != null)
            .map(request -> new Message(request.subject(), request.body()))
            .orElse(null);

    try {
      return submissionService.createInDocuseal(
          template.getAccount(),
          template,
          signers,
          Boolean.TRUE.equals(invitation.sendEmail()),
          message);
    } catch (TemplateWithoutFieldsException e) {
      throw new InvalidInputException("Please add at least one field before inviting signers.");
    }
  }

  private Submission sentSubmission(Long accountId, Long id) {
    return Optional.ofNullable(find(accountId, id).getSubmission())
        .orElseThrow(NotFoundException::new);
  }

  private Document find(Long accountId, Long id) {
    return documents.findByIdAndAccountId(id, accountId).orElseThrow(NotFoundException::new);
  }

  private Document findDraft(Long accountId, Long id) {
    Document document = find(accountId, id);

    if (!document.isDraft()) {
      throw new NotFoundException();
    }
    return document;
  }
}
