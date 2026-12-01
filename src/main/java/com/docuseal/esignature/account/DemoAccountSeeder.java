package com.docuseal.esignature.account;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnBooleanProperty("demo.seed")
class DemoAccountSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoAccountSeeder.class);

  private final AccountRepository accounts;
  private final PasswordEncoder passwordEncoder;

  DemoAccountSeeder(AccountRepository accounts, PasswordEncoder passwordEncoder) {
    this.accounts = accounts;
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    for (DemoAccount demo : DemoAccount.ALL) {
      if (!accounts.existsByEmail(demo.email())) {
        accounts.save(
            new Account(demo.name(), demo.email(), passwordEncoder.encode(DemoAccount.PASSWORD)));
        log.info("Created the demo account {}", demo.email());
      }
    }
  }
}
