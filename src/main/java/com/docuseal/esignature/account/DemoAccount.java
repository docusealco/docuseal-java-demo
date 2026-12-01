package com.docuseal.esignature.account;

import java.util.List;

public record DemoAccount(String name, String email) {

  public static final String PASSWORD = "password";

  public static final List<DemoAccount> ALL =
      List.of(
          new DemoAccount("Northside Tech Meetups", "northside@example.com"),
          new DemoAccount("Lakeshore Running Club", "lakeshore@example.com"),
          new DemoAccount("Summit Events Co", "summit@example.com"));

  public static final List<String> EMAILS = ALL.stream().map(DemoAccount::email).toList();
}
