package com.docuseal.esignature.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class SubmissionTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Test
  void aSignerHasTheMostAdvancedStatusItReached() {
    assertThat(signer(submitter -> {}).getStatus()).isEqualTo(SigningStatus.AWAITING);
    assertThat(signer(submitter -> submitter.record(SubmitterEvent.OPENED, NOW)).getStatus())
        .isEqualTo(SigningStatus.OPENED);
    assertThat(
            signer(
                    submitter -> {
                      submitter.record(SubmitterEvent.OPENED, NOW);
                      submitter.record(SubmitterEvent.STARTED, NOW);
                    })
                .getStatus())
        .isEqualTo(SigningStatus.STARTED);
    assertThat(
            signer(
                    submitter -> {
                      submitter.record(SubmitterEvent.STARTED, NOW);
                      submitter.record(SubmitterEvent.DECLINED, NOW);
                    })
                .getStatus())
        .isEqualTo(SigningStatus.DECLINED);
    assertThat(
            signer(
                    submitter -> {
                      submitter.record(SubmitterEvent.DECLINED, NOW);
                      submitter.record(SubmitterEvent.COMPLETED, NOW);
                    })
                .getStatus())
        .isEqualTo(SigningStatus.COMPLETED);
  }

  @Test
  void aSignerKeepsTheFirstTimeOfEachEvent() {
    Submitter submitter = signer(signer -> {});

    assertThat(submitter.record(SubmitterEvent.OPENED, NOW)).isTrue();
    assertThat(submitter.record(SubmitterEvent.OPENED, NOW.plusSeconds(60))).isFalse();
    assertThat(submitter.getOpenedAt()).isEqualTo(NOW);
  }

  @Test
  void aSubmissionHasTheLeastAdvancedStatusOfItsSigners() {
    Submission submission = submission();
    add(submission, submitter -> submitter.record(SubmitterEvent.COMPLETED, NOW));
    add(submission, submitter -> submitter.record(SubmitterEvent.OPENED, NOW));
    assertThat(submission.getStatus()).isEqualTo(SigningStatus.OPENED);

    add(submission, submitter -> {});
    assertThat(submission.getStatus()).isEqualTo(SigningStatus.AWAITING);

    add(submission, submitter -> submitter.record(SubmitterEvent.DECLINED, NOW));
    assertThat(submission.getStatus()).isEqualTo(SigningStatus.DECLINED);
  }

  @Test
  void aSubmissionIsExpiredOnlyWhileItIsNotCompleted() {
    Submission submission = submission();
    add(submission, submitter -> submitter.record(SubmitterEvent.COMPLETED, NOW));
    submission.setExpiredAt(NOW);
    assertThat(submission.getStatus()).isEqualTo(SigningStatus.EXPIRED);

    submission.setCompletedAt(NOW);
    assertThat(submission.getStatus()).isEqualTo(SigningStatus.COMPLETED);
  }

  @Test
  void aDocumentWithoutASubmissionIsADraft() {
    assertThat(new Document(null, null, null, null).getStatus()).isEqualTo(SigningStatus.DRAFT);
    assertThat(new Document(null, null, submission(), null).getStatus())
        .isEqualTo(SigningStatus.AWAITING);
  }

  private static Submission submission() {
    return new Submission(null, null, 1L);
  }

  private static void add(Submission submission, Consumer<Submitter> setup) {
    Submitter submitter = signer(setup);
    submission.getSubmitters().add(submitter);
  }

  private static Submitter signer(Consumer<Submitter> setup) {
    Submitter submitter = new Submitter(null, 1L, "slug", UUID.randomUUID(), "Signer", null, null);
    setup.accept(submitter);
    return submitter;
  }
}
