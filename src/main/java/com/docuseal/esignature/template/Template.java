package com.docuseal.esignature.template;

import com.docuseal.esignature.account.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "templates")
public class Template {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Account account;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false, unique = true)
  private Long docusealId;

  @Column(nullable = false, unique = true)
  private String slug;

  @Column(nullable = false, unique = true)
  private UUID externalId;

  @Column(nullable = false)
  private boolean reusable;

  @Column(nullable = false)
  private List<String> roles;

  private Instant archivedAt;

  @CreationTimestamp
  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @Version private long version;

  protected Template() {}

  public Template(
      Account account,
      String name,
      Long docusealId,
      String slug,
      UUID externalId,
      boolean reusable,
      List<String> roles) {
    this.account = account;
    this.name = name;
    this.docusealId = docusealId;
    this.slug = slug;
    this.externalId = externalId;
    this.reusable = reusable;
    this.roles = roles;
  }

  public boolean isArchived() {
    return archivedAt != null;
  }

  public Long getId() {
    return id;
  }

  public Account getAccount() {
    return account;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public Long getDocusealId() {
    return docusealId;
  }

  public String getSlug() {
    return slug;
  }

  public UUID getExternalId() {
    return externalId;
  }

  public boolean isReusable() {
    return reusable;
  }

  public List<String> getRoles() {
    return roles;
  }

  public void setRoles(List<String> roles) {
    this.roles = roles;
  }

  public Instant getArchivedAt() {
    return archivedAt;
  }

  public void setArchivedAt(Instant archivedAt) {
    this.archivedAt = archivedAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
