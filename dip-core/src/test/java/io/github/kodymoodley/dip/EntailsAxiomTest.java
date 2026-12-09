package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;
import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.ontology;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;

/// [DefeasibleReasoner#entails], which asks a question written as one axiom.
class EntailsAxiomTest {

  private static final OWLClass BIRD = cls("Bird");
  private static final OWLClass PENGUIN = cls("Penguin");
  private static final OWLClass FLIES = cls("Flies");
  private static final OWLClass HAS_WINGS = cls("HasWings");
  private static final OWLObjectProperty EATS = Owl.property("eats");
  private static final OWLNamedIndividual TWEETY = Owl.individual("tweety");
  private static final OWLNamedIndividual FISH = Owl.individual("fish");
  private static final OWLNamedIndividual KRILL = Owl.individual("krill");

  /// Birds usually fly and have wings; penguins are birds that usually do not fly and usually eat
  /// fish. Tweety is a penguin.
  private static final KnowledgeBase PENGUINS =
      KnowledgeBase.from(
          ontology(
              """
              SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
              SubClassOf(Annotation(dip:defeasible "true") :Bird :HasWings)
              SubClassOf(:Penguin :Bird)
              SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
              SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectHasValue(:eats :fish))
              ClassAssertion(:Penguin :tweety)
              """));

  @ParameterizedTest
  @EnumSource(Closure.class)
  void aSubClassOfAxiomAsksAboutItsDefault(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entails(closure, DF.getOWLSubClassOfAxiom(PENGUIN, HAS_WINGS)))
          .isEqualTo(reasoner.entailsDefault(closure, PENGUIN, HAS_WINGS));
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void anEquivalentClassesAxiomAsksAboutTheDefaultItGives(Closure closure) {
    OWLClassExpression flightlessBird = Owl.and(BIRD, Owl.not(FLIES));
    Default given = Default.forEquivalentClasses(List.of(PENGUIN, flightlessBird));
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(
              reasoner.entails(closure, DF.getOWLEquivalentClassesAxiom(PENGUIN, flightlessBird)))
          .isEqualTo(reasoner.entailsDefault(closure, given.antecedent(), given.consequent()));
    }
  }

  @ParameterizedTest
  @EnumSource(Closure.class)
  void aDisjointClassesAxiomAsksAboutTheDefaultOfEachPair(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      boolean everyPair =
          reasoner.entailsDefault(closure, Owl.or(BIRD, PENGUIN), Owl.not(Owl.and(BIRD, PENGUIN)))
              && reasoner.entailsDefault(
                  closure, Owl.or(BIRD, FLIES), Owl.not(Owl.and(BIRD, FLIES)))
              && reasoner.entailsDefault(
                  closure, Owl.or(PENGUIN, FLIES), Owl.not(Owl.and(PENGUIN, FLIES)));
      assertThat(reasoner.entails(closure, DF.getOWLDisjointClassesAxiom(BIRD, PENGUIN, FLIES)))
          .isEqualTo(everyPair);
    }
  }

  /// Typical birds or non-fliers are not non-flying birds, but typical birds or fliers are flying
  /// birds, so adding `Flies` to the disjoint classes makes one pair fail.
  @Test
  void aDisjointClassesAxiomFollowsOnlyWhenEveryPairDoes() {
    OWLClassExpression notFlies = Owl.not(FLIES);
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entails(Closure.RATIONAL, DF.getOWLDisjointClassesAxiom(BIRD, notFlies)))
          .isTrue();
      assertThat(
              reasoner.entails(
                  Closure.RATIONAL, DF.getOWLDisjointClassesAxiom(BIRD, notFlies, FLIES)))
          .isFalse();
    }
  }

  /// OWLAPI keeps each class of `EquivalentClasses(Bird Bird)` once. The axiom gives the default
  /// `Bird ⊑~ Bird`, which always holds.
  @ParameterizedTest
  @EnumSource(Closure.class)
  void anEquivalenceOfAClassWithItselfFollows(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entails(closure, DF.getOWLEquivalentClassesAxiom(BIRD, BIRD))).isTrue();
    }
  }

  @ParameterizedTest
  @EnumSource(value = Closure.class, names = "PREFERENTIAL", mode = EnumSource.Mode.EXCLUDE)
  void aClassAssertionAsksWhetherTheIndividualIsAnInstanceInEveryExtension(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(reasoner.entails(closure, DF.getOWLClassAssertionAxiom(Owl.not(FLIES), TWEETY)))
          .isTrue();
      assertThat(reasoner.entails(closure, DF.getOWLClassAssertionAxiom(FLIES, TWEETY))).isFalse();
    }
  }

  @ParameterizedTest
  @EnumSource(value = Closure.class, names = "PREFERENTIAL", mode = EnumSource.Mode.EXCLUDE)
  void aRoleAssertionAsksWhetherTheIndividualHasTheValue(Closure closure) {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThat(
              reasoner.entails(closure, DF.getOWLObjectPropertyAssertionAxiom(EATS, TWEETY, FISH)))
          .isTrue();
      assertThat(
              reasoner.entails(closure, DF.getOWLObjectPropertyAssertionAxiom(EATS, TWEETY, KRILL)))
          .isFalse();
    }
  }

  @Test
  void preferentialClosureIsRejectedForAnAssertion() {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThatIllegalArgumentException()
          .isThrownBy(() ->
              reasoner.entails(Closure.PREFERENTIAL, DF.getOWLClassAssertionAxiom(FLIES, TWEETY)));
    }
  }

  @Test
  void anAssertionAboutAnAnonymousIndividualIsRejected() {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThatIllegalArgumentException()
          .isThrownBy(() ->
              reasoner.entails(
                  Closure.RATIONAL,
                  DF.getOWLClassAssertionAxiom(FLIES, DF.getOWLAnonymousIndividual())))
          .withMessageContaining("anonymous individual");
    }
  }

  @Test
  void anAxiomOfAnotherTypeIsRejected() {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThatIllegalArgumentException()
          .isThrownBy(() ->
              reasoner.entails(Closure.RATIONAL, DF.getOWLSubObjectPropertyOfAxiom(EATS, EATS)))
          .withMessageContaining("Only SubClassOf");
    }
  }

  @Test
  @SuppressWarnings("NullAway") // passes null on purpose
  void nullArgumentsAreRejected() {
    try (var reasoner = DefeasibleReasoner.of(PENGUINS)) {
      assertThatNullPointerException()
          .isThrownBy(() -> reasoner.entails(null, DF.getOWLSubClassOfAxiom(BIRD, FLIES)));
      assertThatNullPointerException().isThrownBy(() -> reasoner.entails(Closure.RATIONAL, null));
    }
  }
}
