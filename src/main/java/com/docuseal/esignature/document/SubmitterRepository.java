package com.docuseal.esignature.document;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface SubmitterRepository extends JpaRepository<Submitter, Long> {

  @EntityGraph(attributePaths = {"submission.template", "submission.account"})
  Optional<Submitter> findBySlug(String slug);

  /** Locks the signer's row, so that two webhooks about the same signer are handled in turn. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Submitter> findWithLockByExternalIdAndDocusealId(UUID externalId, Long docusealId);

  long countBySubmissionAndCompletedAtIsNull(Submission submission);
}
