package com.docuseal.esignature.web;

import com.docuseal.esignature.account.Account;
import com.docuseal.esignature.account.AccountRepository;
import com.docuseal.esignature.account.DemoAccount;
import com.docuseal.esignature.docuseal.DocusealProperties;
import com.docuseal.esignature.event.Event;
import com.docuseal.esignature.event.EventRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Health and the configuration the single-page app loads first. */
@RestController
@RequestMapping("/api")
class ConfigController {

  private final AccountRepository accounts;
  private final EventRepository events;
  private final DocusealProperties docuseal;
  private final Clock clock;

  ConfigController(
      AccountRepository accounts,
      EventRepository events,
      DocusealProperties docuseal,
      Clock clock) {
    this.accounts = accounts;
    this.events = events;
    this.docuseal = docuseal;
    this.clock = clock;
  }

  record Health(String status) {}

  record Config(
      DocusealConfig docuseal,
      boolean hasAccounts,
      List<DemoAccount> demoAccounts,
      String demoEventSlug) {}

  record DocusealConfig(
      boolean configured, String embedHost, String formUrl, String templateFormUrl) {}

  @GetMapping("/health")
  Health health() {
    return new Health("ok");
  }

  @GetMapping("/config")
  Config config() {
    List<String> existing =
        accounts.findByEmailIn(DemoAccount.EMAILS).stream().map(Account::getEmail).toList();

    return new Config(
        new DocusealConfig(
            docuseal.isConfigured(),
            docuseal.embedHost(),
            docuseal.formUrl(),
            docuseal.templateFormUrl()),
        accounts.existsBy(),
        DemoAccount.ALL.stream().filter(demo -> existing.contains(demo.email())).toList(),
        events
            .findOpenForRegistration(DemoAccount.EMAILS, LocalDate.now(clock), Limit.of(1))
            .stream()
            .findFirst()
            .map(Event::getSlug)
            .orElse(null));
  }
}
