package com.docuseal.esignature.document;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface SubmissionRepository extends JpaRepository<Submission, Long> {

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<Submission> findWithLockById(Long id);

  /** The submission is found through its signers, whose external ids a caller cannot guess. */
  @Query(
      """
      select distinct submission.id from Submission submission join submission.submitters submitter
      where submission.docusealId = :docusealId and submitter.externalId in :externalIds
      """)
  Optional<Long> findIdByDocusealIdAndSubmitterExternalIds(
      Long docusealId, Collection<UUID> externalIds);
}
