package com.docuseal.esignature.document;

import com.docuseal.esignature.account.Account;
import com.docuseal.esignature.docuseal.DocusealClient;
import com.docuseal.esignature.docuseal.DocusealClient.Message;
import com.docuseal.esignature.docuseal.DocusealClient.Signer;
import com.docuseal.esignature.docuseal.DocusealClient.SubmissionResult;
import com.docuseal.esignature.docuseal.DocusealClient.SubmitterResult;
import com.docuseal.esignature.docuseal.DocusealException;
import com.docuseal.esignature.template.Template;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubmissionService {

  private static final Logger log = LoggerFactory.getLogger(SubmissionService.class);

  private final SubmissionRepository submissions;
  private final SubmitterRepository submitters;
  private final DocusealClient docuseal;

  SubmissionService(
      SubmissionRepository submissions, SubmitterRepository submitters, DocusealClient docuseal) {
    this.submissions = submissions;
    this.submitters = submitters;
    this.docuseal = docuseal;
  }

  /**
   * Creates the submission in DocuSeal, with the signers DocuSeal returned. It is not stored yet:
   * the caller saves it in one transaction with the records that belong to it, and calls {@link
   * #discard} when that fails.
   */
  public Submission createInDocuseal(
      Account account,
      Template template,
      List<Signer> signers,
      boolean sendEmail,
      Message message) {
    SubmissionResult result =
        docuseal.createSubmission(template.getDocusealId(), signers, sendEmail, message);
    Submission submission = new Submission(account, template, result.id());

    for (Signer signer : signers) {
      SubmitterResult submitter =
          result.submitters().stream()
              .filter(item -> signer.externalId().toString().equals(item.externalId()))
              .findFirst()
              .orElseThrow(() -> {
                discard(submission);

                return new DocusealException("DocuSeal did not return the signer " + signer.name());
              });

      submission
          .getSubmitters()
          .add(
              new Submitter(
                  submission,
                  submitter.id(),
                  submitter.slug(),
                  signer.externalId(),
                  signer.name(),
                  signer.email(),
                  signer.role()));
    }
    return submission;
  }

  /**
   * Archives in DocuSeal a submission that could not be stored, so that nobody is left with a
   * signing request this app knows nothing about. Best effort: the failure that led here matters
   * more than this one.
   */
  public void discard(Submission submission) {
    try {
      docuseal.archiveSubmission(submission.getDocusealId());
    } catch (DocusealException e) {
      log.warn("Could not archive the unused submission {}", submission.getDocusealId(), e);
    }
  }

  /**
   * Records what a signer did. DocuSeal can deliver two webhooks about one signer at the same time,
   * so the signer's row is locked and each one sees what the other wrote. When the last signer
   * completes, the submission is completed; its row is locked for that check, so that two signers
   * completing at once see each other.
   */
  @Transactional
  public void recordSubmitterEvent(
      UUID externalId, Long docusealId, SubmitterEvent event, Instant time) {
    Submitter submitter =
        submitters.findWithLockByExternalIdAndDocusealId(externalId, docusealId).orElse(null);

    if (submitter == null || !submitter.record(event, time) || event != SubmitterEvent.COMPLETED) {
      return;
    }
    Submission submission =
        submissions.findWithLockById(submitter.getSubmission().getId()).orElseThrow();

    if (submission.getCompletedAt() == null
        && submitters.countBySubmissionAndCompletedAtIsNull(submission) == 0) {
      submission.setCompletedAt(time);
    }
  }

  /** The row is locked, so that an expiry does not overwrite a completion recorded just now. */
  @Transactional
  public void expire(Long docusealId, Collection<UUID> submitterExternalIds, Instant expiredAt) {
    submissions
        .findIdByDocusealIdAndSubmitterExternalIds(docusealId, submitterExternalIds)
        .flatMap(submissions::findWithLockById)
        .ifPresent(submission -> submission.setExpiredAt(expiredAt));
  }
}
