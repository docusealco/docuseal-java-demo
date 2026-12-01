package com.docuseal.esignature.event;

import com.docuseal.esignature.account.Account;
import com.docuseal.esignature.template.Template;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "events")
public class Event {

  private static final String SLUG_ALPHABET =
      "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
  private static final int SLUG_LENGTH = 14;
  private static final SecureRandom RANDOM = new SecureRandom();

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  private Account account;

  @ManyToOne(fetch = FetchType.LAZY)
  private Template template;

  @Column(nullable = false, unique = true, updatable = false)
  private String slug;

  @Column(nullable = false)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private EventKind kind;

  @Column(nullable = false)
  private LocalDate startsOn;

  private String description;

  private Instant archivedAt;

  @CreationTimestamp
  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @Version private long version;

  protected Event() {}

  public Event(
      Account account, String name, EventKind kind, LocalDate startsOn, String description) {
    this.account = account;
    this.name = name;
    this.kind = kind;
    this.startsOn = startsOn;
    this.description = description;
    this.slug = randomSlug();
  }

  private static String randomSlug() {
    StringBuilder slug = new StringBuilder(SLUG_LENGTH);
    for (int i = 0; i < SLUG_LENGTH; i++) {
      slug.append(SLUG_ALPHABET.charAt(RANDOM.nextInt(SLUG_ALPHABET.length())));
    }
    return slug.toString();
  }

  public boolean isArchived() {
    return archivedAt != null;
  }

  /**
   * @param today the UTC date, which every demo server uses so that they agree with the client
   */
  public boolean isPast(LocalDate today) {
    return startsOn.isBefore(today);
  }

  public boolean isRegistrationOpen(LocalDate today) {
    return template != null && !isArchived() && !isPast(today);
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

  public void setTemplate(Template template) {
    this.template = template;
  }

  public String getSlug() {
    return slug;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public EventKind getKind() {
    return kind;
  }

  public void setKind(EventKind kind) {
    this.kind = kind;
  }

  public LocalDate getStartsOn() {
    return startsOn;
  }

  public void setStartsOn(LocalDate startsOn) {
    this.startsOn = startsOn;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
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
