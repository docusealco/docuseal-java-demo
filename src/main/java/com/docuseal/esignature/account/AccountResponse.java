package com.docuseal.esignature.account;

import com.docuseal.esignature.security.AccountUser;

public record AccountResponse(Long id, String name, String email) {

  public static AccountResponse from(Account account) {
    return new AccountResponse(account.getId(), account.getName(), account.getEmail());
  }

  public static AccountResponse from(AccountUser user) {
    return new AccountResponse(user.id(), user.name(), user.email());
  }
}
