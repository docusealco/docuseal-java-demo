package com.docuseal.esignature.template;

import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateRepository extends JpaRepository<Template, Long> {

  @EntityGraph(attributePaths = "account")
  Optional<Template> findByIdAndAccountId(Long id, Long accountId);

  @EntityGraph(attributePaths = "account")
  Optional<Template> findByIdAndAccountIdAndArchivedAtIsNull(Long id, Long accountId);

  Optional<Template> findByIdAndAccountIdAndReusableTrueAndArchivedAtIsNull(
      Long id, Long accountId);

  Slice<Template> findByAccountIdAndReusableTrueAndArchivedAtIsNull(
      Long accountId, Pageable pageable);

  Slice<Template> findByAccountIdAndReusableTrueAndArchivedAtIsNotNull(
      Long accountId, Pageable pageable);

  boolean existsByIdAndArchivedAtIsNull(Long id);

  long countByAccountIdAndReusableTrueAndArchivedAtIsNull(Long accountId);

  long countByAccountIdAndReusableTrueAndArchivedAtIsNotNull(Long accountId);
}
