package com.docuseal.esignature.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {

  Optional<Account> findByEmail(String email);

  List<Account> findByEmailIn(Collection<String> emails);

  boolean existsByEmail(String email);

  /** Whether there is any account at all. */
  boolean existsBy();
}
