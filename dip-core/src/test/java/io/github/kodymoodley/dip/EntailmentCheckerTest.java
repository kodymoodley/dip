package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;
import static io.github.kodymoodley.dip.Owl.NOTHING;
import static io.github.kodymoodley.dip.Owl.THING;
import static io.github.kodymoodley.dip.Owl.and;
import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.dataProperty;
import static io.github.kodymoodley.dip.Owl.individual;
import static io.github.kodymoodley.dip.Owl.not;
import static io.github.kodymoodley.dip.Owl.or;
import static io.github.kodymoodley.dip.Owl.property;
import static io.github.kodymoodley.dip.Owl.some;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.HermiT.datatypes.MalformedLiteralException;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.SimpleConfiguration;
import org.semanticweb.owlapi.reasoner.TimeOutException;

class EntailmentCheckerTest {

  private static final OWLClass A = cls("A");
  private static final OWLClass B = cls("B");
  private static final OWLClass C = cls("C");
  private static final OWLObjectProperty R = property("r");
  private static final CheckedReasonerFactory HERMIT = CheckedReasonerFactory.hermit();

  /// A data property assertion with a literal that is not an integer, which HermiT rejects.
  private static final OWLAxiom MALFORMED_LITERAL =
      DF.getOWLDataPropertyAssertionAxiom(
          dataProperty("p"), individual("a"), DF.getOWLLiteral("abc", DF.getIntegerOWLDatatype()));

  @Test
  void entailsWhatFollows() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(sub(A, B), sub(B, C)))) {
      assertThat(checker.entails(A, C)).isTrue();
    }
  }

  @Test
  void doesNotEntailWhatDoesNotFollow() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(sub(A, B)))) {
      assertThat(checker.entails(B, A)).isFalse();
    }
  }

  @Test
  void aConceptTheAxiomsDoNotRestrictIsSatisfiable() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(sub(A, NOTHING)))) {
      assertThat(checker.isSatisfiable(B)).isTrue();
    }
  }

  @Test
  void aConceptBelowNothingIsUnsatisfiable() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(sub(A, NOTHING)))) {
      assertThat(checker.isSatisfiable(A)).isFalse();
    }
  }

  @Test
  void conceptsNotInTheAxiomsCanBeChecked() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of())) {
      assertThat(checker.isSatisfiable(and(A, not(A)))).isFalse();
      assertThat(checker.entails(and(A, B), A)).isTrue();
    }
  }

  @Test
  void anInconsistentSetEntailsEverySubsumption() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(sub(THING, A), sub(A, NOTHING)))) {
      assertThat(checker.isConsistent()).isFalse();
      assertThat(checker.entails(B, C)).isTrue();
    }
  }

  @Test
  void anInconsistentSetMakesEveryConceptUnsatisfiable() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(sub(THING, A), sub(A, NOTHING)))) {
      assertThat(checker.isSatisfiable(B)).isFalse();
    }
  }

  @Test
  void anAssertionThatContradictsTheTBoxIsInconsistent() {
    var axioms = Set.of(sub(A, NOTHING), DF.getOWLClassAssertionAxiom(A, individual("a")));
    try (var checker = EntailmentChecker.of(HERMIT, axioms)) {
      assertThat(checker.isConsistent()).isFalse();
    }
  }

  @Test
  void withAddsAxiomsAndLeavesTheOriginalUnchanged() {
    try (var original = EntailmentChecker.of(HERMIT, Set.of(sub(A, B)));
        var extended = original.with(List.of(sub(B, C)))) {
      assertThat(extended.entails(A, C)).isTrue();
      assertThat(original.entails(A, C)).isFalse();
    }
  }

  /// Axioms that HermiT 1.4.5.519 crashes on when given as they are (docs/algorithms.md,
  /// Section 9). Each one is false in every interpretation.
  static Stream<OWLAxiom> axiomsThatHermitSimplifiesToThingSubClassOfNothing() {
    return Stream.of(
        sub(THING, NOTHING),
        sub(THING, not(THING)),
        sub(not(NOTHING), NOTHING),
        sub(THING, and(A, NOTHING)),
        sub(or(A, THING), NOTHING),
        sub(THING, some(R, NOTHING)),
        sub(DF.getOWLObjectMinCardinality(0, R), NOTHING),
        DF.getOWLEquivalentClassesAxiom(THING, NOTHING),
        DF.getOWLDisjointClassesAxiom(THING, A, not(NOTHING)),
        DF.getOWLDisjointUnionAxiom(A, Set.of(THING, not(NOTHING))));
  }

  @ParameterizedTest
  @MethodSource("axiomsThatHermitSimplifiesToThingSubClassOfNothing")
  void anAxiomThatCannotHoldMakesTheSetInconsistentWithoutACrash(OWLAxiom axiom) {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(sub(A, B), axiom))) {
      assertThat(checker.isConsistent()).isFalse();
      assertThat(checker.entails(B, A)).isTrue();
    }
  }

  private record Query(OWLClassExpression sub, OWLClassExpression sup) {}

  @Test
  void splittingClassAxiomsKeepsTheirConsequences() {
    Set<OWLAxiom> axioms =
        Set.of(
            sub(A, some(R, B)),
            DF.getOWLEquivalentClassesAxiom(B, and(C, not(A))),
            DF.getOWLDisjointClassesAxiom(A, C),
            DF.getOWLObjectPropertyDomainAxiom(R, A),
            DF.getOWLDisjointUnionAxiom(cls("D"), Set.of(A, B)));
    var queries =
        List.of(
            new Query(A, some(R, C)),
            new Query(B, not(A)),
            new Query(C, not(A)),
            new Query(some(R, THING), A),
            new Query(cls("D"), or(A, B)),
            new Query(B, A),
            new Query(A, B),
            new Query(B, cls("D")));
    try (var given = EntailmentChecker.of(HERMIT, axioms);
        var split = EntailmentChecker.of(HERMIT, EntailmentChecker.splitClassAxioms(axioms))) {
      for (var query : queries) {
        assertThat(split.entails(query.sub(), query.sup()))
            .as("%s SubClassOf %s", query.sub(), query.sup())
            .isEqualTo(given.entails(query.sub(), query.sup()));
      }
      assertThat(given.entails(A, some(R, C))).isTrue();
      assertThat(given.entails(B, A)).isFalse();
    }
  }

  @Test
  void splittingLeavesOtherAxiomsAlone() {
    OWLAxiom domain = DF.getOWLObjectPropertyDomainAxiom(R, A);
    assertThat(EntailmentChecker.splitClassAxioms(Set.of(domain))).containsExactly(domain);
  }

  @Test
  void splittingSimplifiesTheClassOfAClassAssertion() {
    OWLAxiom assertion = DF.getOWLClassAssertionAxiom(and(A, THING), individual("a"));
    assertThat(EntailmentChecker.splitClassAxioms(Set.of(assertion)))
        .containsExactly(DF.getOWLClassAssertionAxiom(A, individual("a")));
  }

  /// HermiT crashes on a union whose operands all simplify to ⊥ (docs/algorithms.md,
  /// Section 9). The materialisation of `owl:Thing ⊑~ owl:Nothing` is such a union.
  @Test
  void aConceptThatIsNothingInDisguiseIsUnsatisfiable() {
    try (var checker = EntailmentChecker.of(HERMIT, Set.of())) {
      assertThat(checker.isSatisfiable(or(NOTHING, not(THING)))).isFalse();
      assertThat(checker.isSatisfiable(and(A, or(NOTHING, not(THING))))).isFalse();
    }
  }

  @Test
  void anAssertionOfAConceptThatIsNothingInDisguiseIsInconsistent() {
    var assertion = DF.getOWLClassAssertionAxiom(or(NOTHING, not(THING)), individual("a"));
    try (var checker = EntailmentChecker.of(HERMIT, Set.of(assertion))) {
      assertThat(checker.isConsistent()).isFalse();
    }
  }

  @Test
  void aFailureOfTheReasonerBecomesAReasonerFailure() {
    assertThatExceptionOfType(ReasonerFailureException.class)
        .isThrownBy(() -> EntailmentChecker.of(HERMIT, Set.of(MALFORMED_LITERAL)))
        .withMessageStartingWith("HermiT failed while loading the axioms")
        .withCauseInstanceOf(MalformedLiteralException.class);
  }

  @Test
  void withUsesTheFactoryChosenAtTheStart() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    try (var original = EntailmentChecker.of(factory, Set.of(sub(A, B)))) {
      int createdBeforeWith = recording.created;
      try (var extended = original.with(Set.of(sub(B, C)))) {
        assertThat(recording.created).isEqualTo(createdBeforeWith + 1);
        assertThat(extended.entails(A, C)).isTrue();
      }
    }
  }

  @Test
  void closeDisposesOfTheReasoner() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    int disposedBefore = recording.disposed;
    EntailmentChecker.of(factory, Set.of(sub(A, B))).close();
    assertThat(recording.disposed).isEqualTo(disposedBefore + 1);
  }

  @Test
  void aReasonerThatFailedToLoadIsDisposedOf() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    int disposedBefore = recording.disposed;
    recording.failOnFirstCheck = new IllegalStateException("crash while loading");
    try (var checker = EntailmentChecker.of(factory, Set.of(sub(A, B)))) {
      // The first reasoner failed and was disposed of; the second, for the split form, is open.
      assertThat(recording.disposed).isEqualTo(disposedBefore + 1);
      assertThat(checker.entails(A, B)).isTrue();
    }
  }

  @Test
  void afterTheSplitFormWasNeededWithLoadsItStraightAway() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    recording.failOnFirstCheck = new IllegalStateException("crash while loading");
    try (var original = EntailmentChecker.of(factory, Set.of(sub(A, B)))) {
      int createdBeforeWith = recording.created;
      try (var extended = original.with(Set.of(sub(B, C)))) {
        assertThat(recording.created).isEqualTo(createdBeforeWith + 1);
        assertThat(extended.entails(A, C)).isTrue();
      }
    }
  }

  @Test
  void aTimeoutIsReportedWithoutARetry() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    int createdBefore = recording.created;
    recording.failOnFirstCheck = new TimeOutException();
    assertThatExceptionOfType(ReasonerFailureException.class)
        .isThrownBy(() -> EntailmentChecker.of(factory, Set.of(sub(A, B))))
        .withCauseInstanceOf(TimeOutException.class);
    assertThat(recording.created).isEqualTo(createdBefore + 1);
  }

  @Test
  void anInterruptWhileTheSplitFormIsLoadedIsReportedAsAnInterrupt() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    recording.failOnFirstCheck = new IllegalStateException("crash while loading");
    try (var original = EntailmentChecker.of(factory, Set.of(sub(A, B)))) {
      Thread.currentThread().interrupt();
      try {
        assertThatExceptionOfType(ReasoningInterruptedException.class)
            .isThrownBy(() -> original.with(Set.of(sub(B, C))));
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
      } finally {
        assertThat(Thread.interrupted()).isTrue();
      }
    }
  }

  @Test
  void anInterruptDuringALoadThatFailsIsKept() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    recording.failOnFirstCheck = new IllegalStateException("crash while loading");
    recording.interruptBeforeFailing = true;
    try {
      assertThatExceptionOfType(ReasoningInterruptedException.class)
          .isThrownBy(() -> EntailmentChecker.of(factory, Set.of(sub(A, B))));
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      assertThat(Thread.interrupted()).isTrue();
    }
  }

  /// With an OWLAPI configuration, HermiT clears the interrupt status of an interrupted thread
  /// when it is disposed of. DIP gives HermiT its own configuration, but other reasoners may act
  /// the same way.
  @Test
  void disposingOfAReasonerKeepsTheInterruptStatus() throws OWLOntologyCreationException {
    OWLReasoner reasoner =
        new ReasonerFactory()
            .createReasoner(
                OWLManager.createOWLOntologyManager().createOntology(Set.of(sub(A, B))),
                new SimpleConfiguration());
    assertThat(reasoner.isConsistent()).isTrue();
    Thread.currentThread().interrupt();
    try {
      EntailmentChecker.dispose(reasoner);
      assertThat(Thread.currentThread().isInterrupted()).isTrue();
    } finally {
      assertThat(Thread.interrupted()).isTrue();
    }
  }

  @Test
  void whenTheRetryFailsTooBothReasonersAreDisposedOf() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    int createdBefore = recording.created;
    int disposedBefore = recording.disposed;
    recording.failFromCheckNumber = 1;
    assertThatExceptionOfType(ReasonerFailureException.class)
        .isThrownBy(() -> EntailmentChecker.of(factory, Set.of(sub(A, B))))
        .havingCause()
        .isInstanceOf(IllegalStateException.class)
        .satisfies(cause -> assertThat(cause.getSuppressed()).hasSize(1));
    assertThat(recording.created - createdBefore).isEqualTo(2);
    assertThat(recording.disposed - disposedBefore).isEqualTo(2);
  }
}
