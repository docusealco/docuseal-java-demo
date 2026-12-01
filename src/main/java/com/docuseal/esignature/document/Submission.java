package com.docuseal.esignature.document;

import com.docuseal.esignature.account.Account;
import com.docuseal.esignature.template.Template;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "submissions")
public class Submission {

  private static final List<SigningStatus> LEAST_ADVANCED_FIRST =
      List.of(
          SigningStatus.DECLINED,
          SigningStatus.AWAITING,
          SigningStatus.OPENED,
          SigningStatus.STARTED,
          SigningStatus.COMPLETED);

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Account account;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Template template;

  @Column(nullable = false, unique = true)
  private Long docusealId;

  private Instant completedAt;

  private Instant expiredAt;

  @CreationTimestamp
  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @OneToMany(mappedBy = "submission", cascade = CascadeType.ALL, orphanRemoval = true)
  @OrderBy("id")
  @BatchSize(size = 50)
  private List<Submitter> submitters = new ArrayList<>();

  protected Submission() {}

  public Submission(Account account, Template template, Long docusealId) {
    this.account = account;
    this.template = template;
    this.docusealId = docusealId;
  }

  public SigningStatus getStatus() {
    if (expiredAt != null && completedAt == null) {
      return SigningStatus.EXPIRED;
    }
    List<SigningStatus> statuses = submitters.stream().map(Submitter::getStatus).toList();
    return LEAST_ADVANCED_FIRST.stream()
        .filter(statuses::contains)
        .findFirst()
        .orElse(SigningStatus.AWAITING);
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

  public Long getDocusealId() {
    return docusealId;
  }

  public Instant getCompletedAt() {
    return completedAt;
  }

  public void setCompletedAt(Instant completedAt) {
    this.completedAt = completedAt;
  }

  public Instant getExpiredAt() {
    return expiredAt;
  }

  public void setExpiredAt(Instant expiredAt) {
    this.expiredAt = expiredAt;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public List<Submitter> getSubmitters() {
    return submitters;
  }
}
