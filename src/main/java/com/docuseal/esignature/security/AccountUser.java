package com.docuseal.esignature.security;

import com.docuseal.esignature.account.Account;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** The signed-in account as Spring Security keeps it in the session. */
public class AccountUser implements UserDetails, CredentialsContainer {

  private static final long serialVersionUID = 1L;

  private final Long id;
  private final String name;
  private final String email;
  private String passwordHash;

  AccountUser(Account account) {
    this.id = account.getId();
    this.name = account.getName();
    this.email = account.getEmail();
    this.passwordHash = account.getPasswordHash();
  }

  public Long id() {
    return id;
  }

  public String name() {
    return name;
  }

  public String email() {
    return email;
  }

  @Override
  public String getUsername() {
    return email;
  }

  @Override
  public String getPassword() {
    return passwordHash;
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of();
  }

  @Override
  public void eraseCredentials() {
    passwordHash = null;
  }
}
