package com.docuseal.esignature.event;

import com.docuseal.esignature.account.Account;
import com.docuseal.esignature.document.Submitter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "attendees")
public class Attendee {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Account account;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Event event;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  private Submitter submitter;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private String email;

  @CreationTimestamp
  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  protected Attendee() {}

  public Attendee(Event event, Submitter submitter, String name, String email) {
    this.account = event.getAccount();
    this.event = event;
    this.submitter = submitter;
    this.name = name;
    this.email = email;
  }

  public Long getId() {
    return id;
  }

  public Account getAccount() {
    return account;
  }

  public Event getEvent() {
    return event;
  }

  public Submitter getSubmitter() {
    return submitter;
  }

  public String getName() {
    return name;
  }

  public String getEmail() {
    return email;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
