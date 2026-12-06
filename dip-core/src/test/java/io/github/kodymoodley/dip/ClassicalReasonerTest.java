package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;
import static io.github.kodymoodley.dip.Owl.NOTHING;
import static io.github.kodymoodley.dip.Owl.THING;
import static io.github.kodymoodley.dip.Owl.and;
import static io.github.kodymoodley.dip.Owl.cls;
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
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLObjectProperty;

class ClassicalReasonerTest {

  private static final OWLClass A = cls("A");
  private static final OWLClass B = cls("B");
  private static final OWLClass C = cls("C");
  private static final OWLObjectProperty R = property("r");

  @Test
  void entailsWhatFollows() {
    var reasoner = ClassicalReasoner.of(Set.of(sub(A, B), sub(B, C)));
    assertThat(reasoner.entails(A, C)).isTrue();
  }

  @Test
  void doesNotEntailWhatDoesNotFollow() {
    var reasoner = ClassicalReasoner.of(Set.of(sub(A, B)));
    assertThat(reasoner.entails(B, A)).isFalse();
  }

  @Test
  void aConceptIsSatisfiableUnlessTheAxiomsEmptyIt() {
    var reasoner = ClassicalReasoner.of(Set.of(sub(A, NOTHING)));
    assertThat(reasoner.isSatisfiable(B)).isTrue();
    assertThat(reasoner.isSatisfiable(A)).isFalse();
  }

  @Test
  void conceptsNotInTheAxiomsCanBeChecked() {
    var reasoner = ClassicalReasoner.of(Set.of());
    assertThat(reasoner.isSatisfiable(and(A, not(A)))).isFalse();
    assertThat(reasoner.entails(and(A, B), A)).isTrue();
  }

  @Test
  void anInconsistentSetEntailsEverythingAndSatisfiesNothing() {
    var reasoner = ClassicalReasoner.of(Set.of(sub(THING, A), sub(A, NOTHING)));
    assertThat(reasoner.isConsistent()).isFalse();
    assertThat(reasoner.isSatisfiable(B)).isFalse();
    assertThat(reasoner.entails(B, C)).isTrue();
  }

  @Test
  void anAssertionThatContradictsTheTBoxIsInconsistent() {
    var reasoner = ClassicalReasoner.of(Set.of(sub(A, NOTHING), DF.getOWLClassAssertionAxiom(A, individual("a"))));
    assertThat(reasoner.isConsistent()).isFalse();
  }

  @Test
  void withAddsAxiomsAndLeavesTheOriginalUnchanged() {
    var original = ClassicalReasoner.of(Set.of(sub(A, B)));
    var extended = original.with(List.of(sub(B, C)));
    assertThat(extended.entails(A, C)).isTrue();
    assertThat(original.entails(A, C)).isFalse();
    assertThat(original.axioms()).containsExactly(sub(A, B));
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
    var reasoner = ClassicalReasoner.of(Set.of(sub(A, B), axiom));
    assertThat(reasoner.isConsistent()).isFalse();
    assertThat(reasoner.entails(B, A)).isTrue();
  }

  @Test
  void splittingClassAxiomsKeepsTheirConsequences() {
    Set<OWLAxiom> axioms = Set.of(
        sub(A, some(R, B)),
        DF.getOWLEquivalentClassesAxiom(B, and(C, not(A))),
        DF.getOWLDisjointClassesAxiom(A, C),
        DF.getOWLObjectPropertyDomainAxiom(R, A),
        DF.getOWLDisjointUnionAxiom(cls("D"), Set.of(A, B)));
    var given = ClassicalReasoner.of(axioms);
    var split = ClassicalReasoner.of(ClassicalReasoner.splitClassAxioms(axioms));
    var queries = List.of(
        List.of(A, some(R, C)), List.of(B, not(A)), List.of(C, not(A)), List.of(some(R, THING), A),
        List.of(cls("D"), or(A, B)), List.of(B, A), List.of(A, B), List.of(B, cls("D")));
    for (var query : queries) {
      assertThat(split.entails(query.getFirst(), query.getLast()))
          .as("%s SubClassOf %s", query.getFirst(), query.getLast())
          .isEqualTo(given.entails(query.getFirst(), query.getLast()));
    }
    assertThat(given.entails(A, some(R, C))).isTrue();
    assertThat(given.entails(B, A)).isFalse();
  }

  @Test
  void splittingLeavesOtherAxiomsAlone() {
    OWLAxiom assertion = DF.getOWLClassAssertionAxiom(A, individual("a"));
    OWLAxiom domain = DF.getOWLObjectPropertyDomainAxiom(R, A);
    assertThat(ClassicalReasoner.splitClassAxioms(Set.of(assertion, domain))).containsExactlyInAnyOrder(assertion, domain);
  }

  @Test
  void aFailureOfHermitBecomesAReasonerFailure() {
    var p = DF.getOWLDataProperty(IRI.create("urn:test#p"));
    OWLAxiom axiom = DF.getOWLDataPropertyAssertionAxiom(p, individual("a"), DF.getOWLLiteral("abc", DF.getIntegerOWLDatatype()));
    assertThatExceptionOfType(ReasonerFailureException.class)
        .isThrownBy(() -> ClassicalReasoner.of(Set.of(axiom)))
        .withMessageContaining("HermiT")
        .withMessageContaining("malformed");
  }
}
