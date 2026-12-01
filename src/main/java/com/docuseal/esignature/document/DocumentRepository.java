package com.docuseal.esignature.document;

import com.docuseal.esignature.event.Attendee;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DocumentRepository extends JpaRepository<Document, Long> {

  /** Loads everything a single document needs, so it can be read outside a transaction. */
  @EntityGraph(attributePaths = {"template.account", "submission.submitters", "attendee.event"})
  Optional<Document> findByIdAndAccountId(Long id, Long accountId);

  @EntityGraph(attributePaths = {"template", "submission", "attendee.event"})
  Slice<Document> findByAccountIdAndArchivedAtIsNull(Long accountId, Pageable pageable);

  @EntityGraph(attributePaths = {"template", "submission", "attendee.event"})
  Slice<Document> findByAccountIdAndArchivedAtIsNullAndAttendeeIsNotNull(
      Long accountId, Pageable pageable);

  @EntityGraph(attributePaths = {"template", "submission", "attendee.event"})
  Slice<Document> findByAccountIdAndArchivedAtIsNullAndAttendeeIsNull(
      Long accountId, Pageable pageable);

  @EntityGraph(attributePaths = {"template", "submission", "attendee.event"})
  Slice<Document> findByAccountIdAndArchivedAtIsNotNull(Long accountId, Pageable pageable);

  @EntityGraph(attributePaths = "submission")
  List<Document> findByAttendeeIn(Collection<Attendee> attendees);

  @Query(
      """
      select new com.docuseal.esignature.document.DocumentCounts(
        count(d) filter (where d.archivedAt is null),
        count(d) filter (where d.archivedAt is null and d.attendee is not null),
        count(d) filter (where d.archivedAt is null and d.attendee is null),
        count(d) filter (where d.archivedAt is not null))
      from Document d
      where d.account.id = :accountId
      """)
  DocumentCounts countByTab(Long accountId);
}
