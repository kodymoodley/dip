package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.ontology;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.structural.StructuralReasonerFactory;

class DefeasibleReasonerTest {

  private static final OWLClass BIRD = cls("Bird");
  private static final OWLClass PENGUIN = cls("Penguin");
  private static final OWLClass FLIES = cls("Flies");
  private static final OWLClass HAS_WINGS = cls("HasWings");
  private static final OWLNamedIndividual TWEETY = Owl.individual("tweety");
  private static final OWLNamedIndividual NOT_NAMED = Owl.individual("notNamed");

  /// Birds usually fly and have wings; penguins are birds that usually do not fly.
  private static final KnowledgeBase WINGED_PENGUINS =
      KnowledgeBase.from(
          ontology(
              """
              SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
              SubClassOf(Annotation(dip:defeasible "true") :Bird :HasWings)
              SubClassOf(:Penguin :Bird)
              SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
              """));

  /// [#WINGED_PENGUINS] with the assertion that Tweety is a penguin.
  private static final KnowledgeBase TWEETY_THE_PENGUIN =
      KnowledgeBase.of(
          WINGED_PENGUINS.strictAxioms(),
          WINGED_PENGUINS.defaults(),
          Set.of(Owl.DF.getOWLClassAssertionAxiom(PENGUIN, TWEETY)));

  /// Everything is a bird and nothing is a bird, so the knowledge base has no model.
  private static final KnowledgeBase INCONSISTENT =
      KnowledgeBase.of(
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
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, PENGUIN, HAS_WINGS)).isEqualTo(holds);
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void theMoreSpecificDefaultWinsInEveryClosure(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, PENGUIN, Owl.not(FLIES))).isTrue();
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void aDefaultWithAnUnsatisfiableLeftSideFollowsInEveryClosure(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, Owl.and(BIRD, Owl.not(BIRD)), Owl.NOTHING))
          .isTrue();
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void anExceptionalButSatisfiableConceptDoesNotTypicallyBelongToNothing(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      assertThat(reasoner.entailsDefault(closure, PENGUIN, Owl.NOTHING)).isFalse();
    }
  }

  @Test
  void strictSubsumptionsComeFromTheStrictAxioms() {
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      assertThat(reasoner.entailsSubsumption(PENGUIN, BIRD)).isTrue();
      assertThat(reasoner.entailsSubsumption(BIRD, FLIES)).isFalse();
    }
  }

  @Test
  void theRankOfAConceptIsGiven() {
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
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
      assertThatIllegalStateException().isThrownBy(() -> reasoner.entailsInstance(TWEETY, BIRD));
      assertThatIllegalStateException().isThrownBy(() -> reasoner.extensions(Closure.RATIONAL));
      assertThatIllegalStateException()
          .isThrownBy(
              () -> reasoner.entailsInstanceInEveryExtension(Closure.RATIONAL, TWEETY, BIRD));
      assertThatIllegalStateException()
          .isThrownBy(
              () -> reasoner.entailsInstanceInSomeExtension(Closure.RATIONAL, TWEETY, BIRD));
    }
  }

  @Test
  void theRankingIsAvailableForAnInconsistentKnowledgeBase() {
    try (var reasoner = DefeasibleReasoner.of(INCONSISTENT)) {
      assertThat(reasoner.ranking().infiniteRank()).containsExactly(new Default(BIRD, FLIES));
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void aRankingComputedBeforeGivesTheSameAnswers(Closure closure) {
    Ranking ranking;
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      ranking = reasoner.ranking();
    }
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN, ranking)) {
      assertThat(reasoner.ranking()).isEqualTo(ranking);
      assertThat(reasoner.entailsDefault(closure, PENGUIN, HAS_WINGS))
          .isEqualTo(closure != Closure.PREFERENTIAL && closure != Closure.RATIONAL);
    }
  }

  /// The assertions take no part in the ranking, so a ranking computed before is checked
  /// against them again.
  @Test
  void withARankingComputedBeforeTheAssertionsAreStillCheckedForConsistency() {
    Ranking ranking;
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      ranking = reasoner.ranking();
    }
    var tweetyIsNotABird =
        KnowledgeBase.of(
            WINGED_PENGUINS.strictAxioms(),
            WINGED_PENGUINS.defaults(),
            Set.of(
                Owl.DF.getOWLClassAssertionAxiom(PENGUIN, TWEETY),
                Owl.DF.getOWLClassAssertionAxiom(Owl.not(BIRD), TWEETY)));
    try (var reasoner = DefeasibleReasoner.of(tweetyIsNotABird, ranking, new ReasonerFactory())) {
      assertThat(reasoner.isConsistent()).isFalse();
    }
  }

  @Test
  void aRankingOfAnotherKnowledgeBaseIsRejected() {
    Ranking penguinRanking;
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      penguinRanking = reasoner.ranking();
    }
    assertThatIllegalArgumentException()
        .isThrownBy(() -> DefeasibleReasoner.of(INCONSISTENT, penguinRanking));
  }

  @Test
  void aReasonerThatIgnoresAxiomsIsRejected() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> DefeasibleReasoner.of(WINGED_PENGUINS, new StructuralReasonerFactory()));
  }

  @Test
  void closeDisposesOfEveryReasonerIncludingThoseOfPreferentialQuestions() {
    var recording = new RecordingHermitFactory();
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS, recording)) {
      reasoner.entailsDefault(Closure.PREFERENTIAL, PENGUIN, HAS_WINGS);
    }
    assertThat(recording.disposed).isEqualTo(recording.created);
  }

  @Test
  void questionsAboutIndividualsDisposeOfTheReasonersTheyMake() {
    var recording = new RecordingHermitFactory();
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN, recording)) {
      reasoner.entailsInstance(TWEETY, BIRD);
      reasoner.entailsInstanceInEveryExtension(Closure.LEXICOGRAPHIC, TWEETY, HAS_WINGS);
      reasoner.entailsInstanceInSomeExtension(Closure.BASIC_RELEVANT, NOT_NAMED, HAS_WINGS);
    }
    assertThat(recording.disposed).isEqualTo(recording.created);
  }

  /// Like [#aDefaultOutsideTheConflictIsKeptOnlyByTheStrongerClosures], for an individual that
  /// is a penguin (docs/algorithms.md, Section 7).
  @ParameterizedTest
  @CsvSource({
    "RATIONAL, false",
    "BASIC_RELEVANT, true",
    "MINIMAL_RELEVANT, true",
    "LEXICOGRAPHIC, true"
  })
  void anIndividualKeepsADefaultOutsideTheConflictOnlyInTheStrongerClosures(
      Closure closure, boolean holds) {
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      assertThat(reasoner.entailsInstanceInEveryExtension(closure, TWEETY, HAS_WINGS))
          .isEqualTo(holds);
      assertThat(reasoner.entailsInstanceInSomeExtension(closure, TWEETY, HAS_WINGS))
          .isEqualTo(holds);
    }
  }

  @ParameterizedTest
  @EnumSource(value = Closure.class, names = "PREFERENTIAL", mode = EnumSource.Mode.EXCLUDE)
  void theMoreSpecificDefaultWinsForAnIndividual(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      assertThat(reasoner.entailsInstanceInEveryExtension(closure, TWEETY, Owl.not(FLIES)))
          .isTrue();
      assertThat(reasoner.extensions(closure)).hasSize(1);
    }
  }

  /// An individual not named in the assertions is answered like the concept `owl:Thing`
  /// (docs/algorithms.md, Section 7). A typical thing is not a penguin, because penguins are
  /// exceptional; it need not fly, because it need not be a bird.
  @ParameterizedTest
  @EnumSource(value = Closure.class, names = "PREFERENTIAL", mode = EnumSource.Mode.EXCLUDE)
  void anIndividualNotNamedInTheAssertionsIsAnsweredLikeThing(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      for (OWLClassExpression concept : List.of(Owl.not(PENGUIN), Owl.or(Owl.not(BIRD), FLIES))) {
        assertThat(reasoner.entailsInstanceInEveryExtension(closure, NOT_NAMED, concept))
            .as("%s", concept)
            .isTrue()
            .isEqualTo(reasoner.entailsDefault(closure, Owl.THING, concept));
      }
      assertThat(reasoner.entailsInstanceInSomeExtension(closure, NOT_NAMED, FLIES)).isFalse();
    }
  }

  @Test
  void strictInstancesComeFromTheStrictAxiomsAndTheAssertions() {
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      assertThat(reasoner.entailsInstance(TWEETY, BIRD)).isTrue();
      assertThat(reasoner.entailsInstance(TWEETY, Owl.not(FLIES))).isFalse();
    }
  }

  @ParameterizedTest
  @EnumSource(value = Closure.class, names = "PREFERENTIAL", mode = EnumSource.Mode.EXCLUDE)
  void everyExtensionHoldsTheAssertionsAndOneMore(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      for (var extension : reasoner.extensions(closure)) {
        assertThat(extension)
            .containsAll(TWEETY_THE_PENGUIN.assertions())
            .hasSize(TWEETY_THE_PENGUIN.assertions().size() + 1);
      }
    }
  }

  @Test
  void anEmptyAboxHasOneEmptyExtension() {
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      assertThat(reasoner.extensions(Closure.RATIONAL)).containsExactly(Set.of());
    }
  }

  @Test
  void preferentialClosureIsRejectedForIndividuals() {
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      assertThatIllegalArgumentException()
          .isThrownBy(() -> reasoner.extensions(Closure.PREFERENTIAL))
          .withMessageContaining("Preferential closure");
      assertThatIllegalArgumentException()
          .isThrownBy(
              () -> reasoner.entailsInstanceInEveryExtension(Closure.PREFERENTIAL, TWEETY, BIRD));
      assertThatIllegalArgumentException()
          .isThrownBy(
              () -> reasoner.entailsInstanceInSomeExtension(Closure.PREFERENTIAL, TWEETY, BIRD));
    }
  }

  @Test
  @SuppressWarnings("NullAway") // passes null on purpose
  void nullArgumentsAreRejected() {
    assertThatNullPointerException().isThrownBy(() -> DefeasibleReasoner.of(null));
    assertThatNullPointerException()
        .isThrownBy(() -> DefeasibleReasoner.of(WINGED_PENGUINS, (OWLReasonerFactory) null));
    assertThatNullPointerException()
        .isThrownBy(() -> DefeasibleReasoner.of(WINGED_PENGUINS, (Ranking) null));
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      Ranking ranking = reasoner.ranking();
      assertThatNullPointerException()
          .isThrownBy(() -> DefeasibleReasoner.of(null, ranking, new ReasonerFactory()));
      assertThatNullPointerException()
          .isThrownBy(
              () -> DefeasibleReasoner.of(WINGED_PENGUINS, (Ranking) null, new ReasonerFactory()));
      assertThatNullPointerException()
          .isThrownBy(
              () -> DefeasibleReasoner.of(WINGED_PENGUINS, ranking, (OWLReasonerFactory) null));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsDefault(null, BIRD, FLIES));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsDefault(Closure.RATIONAL, null, FLIES));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsDefault(Closure.RATIONAL, BIRD, null));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsSubsumption(null, FLIES));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsSubsumption(BIRD, null));
      assertThatNullPointerException().isThrownBy(() -> reasoner.rankOf(null));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsInstance(null, BIRD));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entailsInstance(TWEETY, null));
      assertThatNullPointerException().isThrownBy(() -> reasoner.extensions(null));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsInstanceInEveryExtension(null, TWEETY, BIRD));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsInstanceInEveryExtension(Closure.RATIONAL, null, BIRD));
      assertThatNullPointerException()
          .isThrownBy(
              () -> reasoner.entailsInstanceInEveryExtension(Closure.RATIONAL, TWEETY, null));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsInstanceInSomeExtension(null, TWEETY, BIRD));
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entailsInstanceInSomeExtension(Closure.RATIONAL, null, BIRD));
      assertThatNullPointerException()
          .isThrownBy(
              () -> reasoner.entailsInstanceInSomeExtension(Closure.RATIONAL, TWEETY, null));
    }
  }

  /// HermiT crashes on a union whose operands all simplify to ⊥, and the materialisation of
  /// `owl:Thing ⊑~ owl:Nothing` is one (docs/algorithms.md, Section 9). That default holds for
  /// no element at all, so it has infinite rank and the knowledge base has no model.
  @Test
  void aDefaultThatNothingCanSatisfyMakesTheKnowledgeBaseInconsistentWithoutACrash() {
    var kb = KnowledgeBase.of(Set.of(), List.of(new Default(Owl.THING, Owl.NOTHING)), Set.of());
    try (var reasoner = DefeasibleReasoner.of(kb)) {
      assertThat(reasoner.isConsistent()).isFalse();
      assertThat(reasoner.ranking().infiniteRank())
          .containsExactly(new Default(Owl.THING, Owl.NOTHING));
    }
  }

  @ParameterizedTest
  @EnumSource(value = Closure.class, names = "PREFERENTIAL", mode = EnumSource.Mode.EXCLUDE)
  void conceptsThatAreNothingInDisguiseAreAnsweredWithoutACrash(Closure closure) {
    var nothing = Owl.or(Owl.NOTHING, Owl.not(Owl.THING));
    try (var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN)) {
      assertThat(reasoner.entailsDefault(closure, nothing, FLIES)).isTrue();
      assertThat(reasoner.entailsDefault(closure, BIRD, Owl.not(nothing))).isTrue();
      assertThat(reasoner.entailsInstanceInEveryExtension(closure, TWEETY, nothing)).isFalse();
    }
  }

  /// With a nominal in the strict axioms, an individual that the assertions do not name can
  /// still be known: here Tweety is a penguin by a strict axiom, so it is presumably not a flier,
  /// although a typical thing need not be (docs/algorithms.md, Section 7).
  @Test
  void anIndividualKnownOnlyThroughANominalIsNotAnsweredLikeThing() {
    var nominal =
        KnowledgeBase.of(
            List.of(Owl.sub(PENGUIN, BIRD), Owl.sub(Owl.DF.getOWLObjectOneOf(TWEETY), PENGUIN)),
            WINGED_PENGUINS.defaults(),
            Set.of());
    try (var reasoner = DefeasibleReasoner.of(nominal)) {
      assertThat(reasoner.entailsInstanceInEveryExtension(Closure.RATIONAL, TWEETY, Owl.not(FLIES)))
          .isTrue();
      assertThat(reasoner.entailsDefault(Closure.RATIONAL, Owl.THING, Owl.not(FLIES))).isFalse();
    }
  }

  @Test
  void aClosedReasonerAnswersNoQuestion() {
    var reasoner = DefeasibleReasoner.of(TWEETY_THE_PENGUIN);
    reasoner.close();
    assertThatIllegalStateException().isThrownBy(reasoner::ranking).withMessageContaining("closed");
    assertThatIllegalStateException().isThrownBy(reasoner::isConsistent);
    assertThatIllegalStateException().isThrownBy(() -> reasoner.rankOf(BIRD));
    assertThatIllegalStateException().isThrownBy(() -> reasoner.entailsSubsumption(BIRD, FLIES));
    assertThatIllegalStateException()
        .isThrownBy(() -> reasoner.entailsDefault(Closure.RATIONAL, BIRD, FLIES));
    assertThatIllegalStateException().isThrownBy(() -> reasoner.entailsInstance(TWEETY, BIRD));
    assertThatIllegalStateException().isThrownBy(() -> reasoner.extensions(Closure.RATIONAL));
    assertThatIllegalStateException()
        .isThrownBy(() -> reasoner.entailsInstanceInEveryExtension(Closure.RATIONAL, TWEETY, BIRD));
    assertThatIllegalStateException()
        .isThrownBy(() -> reasoner.entailsInstanceInSomeExtension(Closure.RATIONAL, TWEETY, BIRD));
  }

  @Test
  void closingTwiceDisposesOfTheReasonerOnce() {
    var recording = new RecordingHermitFactory();
    var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS, recording);
    reasoner.close();
    reasoner.close();
    assertThat(recording.disposed).isEqualTo(recording.created);
  }

  @Test
  void everyClosureButPreferentialAppliesToIndividuals() {
    for (Closure closure : Closure.values()) {
      assertThat(closure.appliesToIndividuals())
          .as("%s", closure)
          .isEqualTo(closure != Closure.PREFERENTIAL);
    }
  }

  @Test
  void anInterruptedThreadStopsTheQuestionAndStaysInterrupted() {
    try (var reasoner = DefeasibleReasoner.of(WINGED_PENGUINS)) {
      Thread.currentThread().interrupt();
      try {
        assertThatExceptionOfType(ReasoningInterruptedException.class)
            .isThrownBy(() -> reasoner.entailsDefault(Closure.LEXICOGRAPHIC, PENGUIN, HAS_WINGS));
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
      } finally {
        // Clears the interrupt status, so that it does not leak into other tests.
        assertThat(Thread.interrupted()).isTrue();
      }
    }
  }

  /// A question about one individual needs only that individual's cluster, and with no links
  /// between individuals rational closure finds the only extension at once
  /// (docs/algorithms.md, Section 7). Without these, the question loaded about 1,500 reasoners.
  @Test
  void aQuestionAboutOneOfManyUnlinkedIndividualsLoadsFewReasoners() {
    List<OWLAxiom> assertions = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      assertions.add(
          Owl.DF.getOWLClassAssertionAxiom(i % 2 == 0 ? PENGUIN : BIRD, Owl.individual("i" + i)));
    }
    var kb =
        KnowledgeBase.of(WINGED_PENGUINS.strictAxioms(), WINGED_PENGUINS.defaults(), assertions);
    var recording = new RecordingHermitFactory();
    try (var reasoner = DefeasibleReasoner.of(kb, recording)) {
      assertThat(
              reasoner.entailsInstanceInEveryExtension(
                  Closure.RATIONAL, Owl.individual("i0"), Owl.not(FLIES)))
          .isTrue();
    }
    assertThat(recording.created).isLessThanOrEqualTo(15);
  }

  /// Nobody is a friend of a lonely person, and John is lonely, so strictly Kody is no friend of
  /// John. Kody and John share no assertion, so they are in different clusters, but the
  /// question names John, so it must use John's cluster too (docs/algorithms.md, Section 7).
  private static final KnowledgeBase LONELY_JOHN =
      KnowledgeBase.from(
          Owl.ontology(
              """
              Declaration(ObjectProperty(:friendOf))
              SubClassOf(:Lonely ObjectAllValuesFrom(ObjectInverseOf(:friendOf) owl:Nothing))
              SubClassOf(Annotation(dip:defeasible "true") :Person :Friendly)
              ClassAssertion(:Lonely :john)
              ClassAssertion(:Person :kody)
              """));

  @ParameterizedTest
  @EnumSource(value = Closure.class, names = "PREFERENTIAL", mode = EnumSource.Mode.EXCLUDE)
  void aQuestionThatNamesAnotherIndividualUsesThatIndividualsCluster(Closure closure) {
    var notFriendOfJohn =
        Owl.not(Owl.DF.getOWLObjectHasValue(Owl.property("friendOf"), Owl.individual("john")));
    try (var reasoner = DefeasibleReasoner.of(LONELY_JOHN)) {
      assertThat(reasoner.entailsInstance(Owl.individual("kody"), notFriendOfJohn)).isTrue();
      assertThat(
              reasoner.entailsInstanceInEveryExtension(
                  closure, Owl.individual("kody"), notFriendOfJohn))
          .isTrue();
      assertThat(reasoner.entailsInstanceInEveryExtension(closure, NOT_NAMED, notFriendOfJohn))
          .isTrue();
    }
  }
}
