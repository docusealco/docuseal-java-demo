package com.docuseal.esignature.document;

import com.docuseal.esignature.account.Account;
import com.docuseal.esignature.event.Attendee;
import com.docuseal.esignature.template.Template;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "documents")
public class Document {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Account account;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Template template;

  @OneToOne(fetch = FetchType.LAZY)
  private Submission submission;

  @OneToOne(fetch = FetchType.LAZY)
  private Attendee attendee;

  private Instant archivedAt;

  @CreationTimestamp
  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @Version private long version;

  protected Document() {}

  public Document(Account account, Template template, Submission submission, Attendee attendee) {
    this.account = account;
    this.template = template;
    this.submission = submission;
    this.attendee = attendee;
  }

  public SigningStatus getStatus() {
    return submission == null ? SigningStatus.DRAFT : submission.getStatus();
  }

  public boolean isArchived() {
    return archivedAt != null;
  }

  public boolean isDraft() {
    return submission == null && !isArchived();
  }

  public Long getId() {
    return id;
  }

  public Account getAccount() {
    return account;
  }

  public Template getTemplate() {
    return template;
  }

  public Submission getSubmission() {
    return submission;
  }

  public void setSubmission(Submission submission) {
    this.submission = submission;
  }

  public Attendee getAttendee() {
    return attendee;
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
