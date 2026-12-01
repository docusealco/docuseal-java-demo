package com.docuseal.esignature.event;

import com.docuseal.esignature.template.Template;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EventRepository extends JpaRepository<Event, Long> {

  @EntityGraph(attributePaths = "template")
  Optional<Event> findByIdAndAccountId(Long id, Long accountId);

  @EntityGraph(attributePaths = {"template", "account"})
  Optional<Event> findBySlugAndArchivedAtIsNull(String slug);

  @EntityGraph(attributePaths = "template")
  Slice<Event> findByAccountIdAndArchivedAtIsNull(Long accountId, Pageable pageable);

  @EntityGraph(attributePaths = "template")
  Slice<Event> findByAccountIdAndArchivedAtIsNotNull(Long accountId, Pageable pageable);

  @Query(
      """
      select e from Event e
      where e.account.id = :accountId
        and e.template.id = :templateId
        and e.archivedAt is null
        and e.id <> :eventId
      order by e.startsOn
      """)
  List<Event> findOthersUsingTemplate(Long accountId, Long templateId, Long eventId);

  @Query(
      """
      select e from Event e
      where e.account.email in :accountEmails
        and e.template is not null
        and e.archivedAt is null
        and e.startsOn >= :today
      order by e.startsOn
      """)
  List<Event> findOpenForRegistration(
      Collection<String> accountEmails, LocalDate today, Limit limit);

  boolean existsByIdAndTemplateAndArchivedAtIsNull(Long id, Template template);

  long countByAccountIdAndArchivedAtIsNull(Long accountId);

  long countByAccountIdAndArchivedAtIsNotNull(Long accountId);

  @Modifying
  @Query("update versioned Event e set e.template = null where e.template.id = :templateId")
  void detachTemplate(Long templateId);
}
