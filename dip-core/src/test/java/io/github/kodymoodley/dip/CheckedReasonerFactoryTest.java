package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.reasoner.structural.StructuralReasonerFactory;

class CheckedReasonerFactoryTest {

  @Test
  void hermitPassesTheCheck() {
    assertThat(CheckedReasonerFactory.check(new ReasonerFactory()).reasonerName())
        .isEqualTo("HermiT");
  }

  @Test
  void aReasonerThatIgnoresAxiomsIsRejected() {
    // OWLAPI's structural reasoner only looks at the form of axioms (docs/audit.md, finding L19).
    assertThatIllegalArgumentException()
        .isThrownBy(() -> CheckedReasonerFactory.check(new StructuralReasonerFactory()))
        .withMessageContaining("Structural")
        .withMessageContaining("sound and complete");
  }

  @Test
  void aReasonerThatFailsIsRejected() {
    var failing = new RecordingHermitFactory();
    failing.failOnCreate = new UnsupportedOperationException("no class expressions");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> CheckedReasonerFactory.check(failing))
        .withMessageContaining("failed on a basic check")
        .withCauseInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void theCheckDisposesOfEveryReasonerItCreates() {
    var recording = new RecordingHermitFactory();
    CheckedReasonerFactory.check(recording);
    assertThat(recording.created).isPositive();
    assertThat(recording.disposed).isEqualTo(recording.created);
  }

  @Test
  @SuppressWarnings("NullAway") // passes null on purpose
  void nullFactoryIsRejected() {
    assertThatNullPointerException().isThrownBy(() -> CheckedReasonerFactory.check(null));
  }

  @Test
  void hermitSupportsNominals() {
    assertThat(CheckedReasonerFactory.hermit().supportsNominals()).isTrue();
  }

  /// A reasoner without nominals is still accepted; it just does not get the nominal path.
  @Test
  void aReasonerThatRefusesNominalsIsAcceptedWithoutThem() {
    assertThat(CheckedReasonerFactory.check(new HermitWithoutNominals()).supportsNominals())
        .isFalse();
  }
}
