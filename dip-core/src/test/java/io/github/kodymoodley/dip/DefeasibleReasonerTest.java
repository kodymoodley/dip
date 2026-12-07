package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.ontology;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.reasoner.structural.StructuralReasonerFactory;

class DefeasibleReasonerTest {

  private static final OWLClass BIRD = cls("Bird");
  private static final OWLClass PENGUIN = cls("Penguin");
  private static final OWLClass FLIES = cls("Flies");
  private static final OWLClass HAS_WINGS = cls("HasWings");

  /// Birds usually fly and have wings; penguins are birds that usually do not fly.
  private static final KnowledgeBase PENGUINS =
      KnowledgeBase.from(
          ontology(
              """
              SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
              SubClassOf(Annotation(dip:defeasible "true") :Bird :HasWings)
              SubClassOf(:Penguin :Bird)
              SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
              """));

  /// Everything is a bird and nothing is a bird, so the knowledge base has no model.
  private static final KnowledgeBase INCONSISTENT =
      new KnowledgeBase(
          Set.of(sub(Owl.THING, BIRD), sub(BIRD, Owl.NOTHING)),
          List.of(new Default(BIRD, FLIES)),
          Set.of());

  /// Penguins usually have wings only in the closures that keep the defaults that play no part
  /// in the conflict about flying (docs/algorithms.md, Sections 6.3 to 6.6).
  @ParameterizedTest
  @CsvSource({
    "PREFERENTIAL, false",
    "RATIONAL, false",
    "BASIC_RELEVANT, true",
    "MINIMAL_RELEVANT, true",
    "LEXICOGRAPHIC, true"
  })
  void aDefaultOutsideTheConflictIsKeptOnlyByTheStrongerClosures(Closure closure, boolean holds) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, PENGUIN, HAS_WINGS)).isEqualTo(holds);
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void theMoreSpecificDefaultWinsInEveryClosure(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, PENGUIN, Owl.not(FLIES))).isTrue();
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void aDefaultWithAnUnsatisfiableLeftSideFollowsInEveryClosure(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, Owl.and(BIRD, Owl.not(BIRD)), Owl.NOTHING))
          .isTrue();
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void anExceptionalButSatisfiableConceptDoesNotTypicallyBelongToNothing(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, PENGUIN, Owl.NOTHING)).isFalse();
    }
  }

  @Test
  void strictSubsumptionsComeFromTheStrictAxioms() {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entailsSubsumption(PENGUIN, BIRD)).isTrue();
      assertThat(reasoner.entailsSubsumption(BIRD, FLIES)).isFalse();
    }
  }

  @Test
  void theRankOfAConceptIsGiven() {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.rankOf(PENGUIN)).isEqualTo(new Rank.Finite(1));
    }
  }

  @Test
  void questionsAboutAnInconsistentKnowledgeBaseThrow() {
    try (var reasoner = DefeasibleReasoner.of(INCONSISTENT)) {
      assertThat(reasoner.isConsistent()).isFalse();
      assertThatIllegalStateException()
          .isThrownBy(() -> reasoner.entailsDefault(Closure.RATIONAL, BIRD, FLIES))
          .withMessageContaining("inconsistent");
      assertThatIllegalStateException().isThrownBy(() -> reasoner.entailsSubsumption(BIRD, FLIES));
      assertThatIllegalStateException().isThrownBy(() -> reasoner.rankOf(BIRD));
    }
  }

  @Test
  void theRankingIsAvailableForAnInconsistentKnowledgeBase() {
    try (var reasoner = DefeasibleReasoner.of(INCONSISTENT)) {
      assertThat(reasoner.ranking().infiniteRank()).containsExactly(new Default(BIRD, FLIES));
    }
  }

  @Test
  void aReasonerThatIgnoresAxiomsIsRejected() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> DefeasibleReasoner.of(PENGUINS, new StructuralReasonerFactory()));
  }

  @Test
  void closeDisposesOfEveryReasonerIncludingThoseOfPreferentialQuestions() {
    var recording = new RecordingHermitFactory();
    try (var reasoner = DefeasibleReasoner.of(PENGUINS, recording)) {
      reasoner.entailsDefault(Closure.PREFERENTIAL, PENGUIN, HAS_WINGS);
    }
    assertThat(recording.disposed).isEqualTo(recording.created);
  }

  @Test
  @SuppressWarnings("NullAway") // passes null on purpose
  void nullArgumentsAreRejected() {
    assertThatNullPointerException().isThrownBy(() -> DefeasibleReasoner.of(null));
    assertThatNullPointerException().isThrownBy(() -> DefeasibleReasoner.of(PENGUINS, null));
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsDefault(null, BIRD, FLIES));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsDefault(Closure.RATIONAL, null, FLIES));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsDefault(Closure.RATIONAL, BIRD, null));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsSubsumption(null, FLIES));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsSubsumption(BIRD, null));
      assertThatNullPointerException().isThrownBy(() -> reasoner.rankOf(null));
    }
  }
}
