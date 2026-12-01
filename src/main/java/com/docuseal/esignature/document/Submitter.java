package com.docuseal.esignature.document;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "submitters")
public class Submitter {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Submission submission;

  @Column(nullable = false, unique = true)
  private Long docusealId;

  @Column(nullable = false, unique = true)
  private String slug;

  @Column(nullable = false, unique = true)
  private UUID externalId;

  @Column(nullable = false)
  private String name;

  private String email;

  private String role;

  private Instant openedAt;

  private Instant startedAt;

  private Instant declinedAt;

  private Instant completedAt;

  @CreationTimestamp
  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  protected Submitter() {}

  public Submitter(
      Submission submission,
      Long docusealId,
      String slug,
      UUID externalId,
      String name,
      String email,
      String role) {
    this.submission = submission;
    this.docusealId = docusealId;
    this.slug = slug;
    this.externalId = externalId;
    this.name = name;
    this.email = email;
    this.role = role;
  }

  public SigningStatus getStatus() {
    if (completedAt != null) {
      return SigningStatus.COMPLETED;
    }
    if (declinedAt != null) {
      return SigningStatus.DECLINED;
    }
    if (startedAt != null) {
      return SigningStatus.STARTED;
    }
    if (openedAt != null) {
      return SigningStatus.OPENED;
    }
    return SigningStatus.AWAITING;
  }

  /**
   * Sets the time of the signer's first open, start, decline or completion.
   *
   * @return false when that time was already set, so nothing changed
   */
  boolean record(SubmitterEvent event, Instant time) {
    Instant recorded =
        switch (event) {
          case OPENED -> openedAt;
          case STARTED -> startedAt;
          case DECLINED -> declinedAt;
          case COMPLETED -> completedAt;
        };
    if (recorded != null) {
      return false;
    }
    switch (event) {
      case OPENED -> openedAt = time;
      case STARTED -> startedAt = time;
      case DECLINED -> declinedAt = time;
      case COMPLETED -> completedAt = time;
    }
    return true;
  }

  public Long getId() {
    return id;
  }

  public Submission getSubmission() {
    return submission;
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

  public String getName() {
    return name;
  }

  public String getEmail() {
    return email;
  }

  public String getRole() {
    return role;
  }

  public Instant getOpenedAt() {
    return openedAt;
  }

  public Instant getStartedAt() {
    return startedAt;
  }

  public Instant getDeclinedAt() {
    return declinedAt;
  }

  public Instant getCompletedAt() {
    return completedAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
