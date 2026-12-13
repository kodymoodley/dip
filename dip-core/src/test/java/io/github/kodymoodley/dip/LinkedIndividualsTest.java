package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// Questions about individuals that something other than the assertions links: a nominal, the
/// top object property, a key or a rule in the strict axioms. Such individuals must stay in one
/// cluster (docs/algorithms.md, Section 7, "Clusters"). In each knowledge base below, a is a
/// bird and birds usually fly, but the strict axioms make a unable to fly because of an
/// assertion about b, with which a shares no assertion. If a and b were put in different
/// clusters, a would get the default, the combined extension would be inconsistent, and every
/// question about a would wrongly hold.
class LinkedIndividualsTest {

  private static final OWLClass FLIES = cls("Flies");
  private static final OWLNamedIndividual A = Owl.individual("a");

  private static final String BIRDS_FLY =
      """
      Declaration(Class(:Bird)) Declaration(Class(:Penguin)) Declaration(Class(:Flies))
      Declaration(NamedIndividual(:a)) Declaration(NamedIndividual(:b))
      SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
      ClassAssertion(:Bird :a)
      """;

  static Stream<Arguments> linkedKnowledgeBases() {
    return Stream.of(
            Arguments.of(
                "a nominal makes a and b the same individual",
                """
                EquivalentClasses(ObjectOneOf(:a) ObjectOneOf(:b))
                ClassAssertion(ObjectComplementOf(:Flies) :b)
                """),
            Arguments.of(
                "the top object property: if any penguin exists, nothing flies",
                """
                SubClassOf(:Penguin ObjectAllValuesFrom(owl:topObjectProperty ObjectComplementOf(:Flies)))
                ClassAssertion(:Penguin :b)
                """),
            Arguments.of(
                "a key makes a and b the same individual",
                """
                Declaration(DataProperty(:ring))
                HasKey(owl:Thing () (:ring))
                DataPropertyAssertion(:ring :a "R1")
                DataPropertyAssertion(:ring :b "R1")
                ClassAssertion(ObjectComplementOf(:Flies) :b)
                """),
            Arguments.of(
                "a rule: if any penguin exists, no bird flies",
                """
                DLSafeRule(Body(ClassAtom(:Penguin Variable(:x)) ClassAtom(:Bird Variable(:y)))
                    Head(ClassAtom(ObjectComplementOf(:Flies) Variable(:y))))
                ClassAssertion(:Penguin :b)
                """))
        .flatMap(kb ->
            Stream.of(ReasonerPath.values())
                .flatMap(path ->
                    Stream.of(Closure.values())
                        .filter(Closure::appliesToIndividuals)
                        .map(closure -> Arguments.of(kb.get()[0], kb.get()[1], path, closure))));
  }

  @ParameterizedTest(name = "{0}, {2}, {3}")
  @MethodSource("linkedKnowledgeBases")
  void individualsLinkedOutsideTheAssertionsShareTheirExtensions(
      String description, String link, ReasonerPath path, Closure closure) {
    var kb = KnowledgeBase.from(Owl.ontology(BIRDS_FLY + link));
    try (var reasoner = path.reasonerFor(kb)) {
      assertThat(reasoner.isConsistent()).as(description).isTrue();
      assertThat(reasoner.entailsInstanceInEveryExtension(closure, A, FLIES))
          .as("a flies, when %s", description)
          .isFalse();
      assertThat(reasoner.entailsInstanceInEveryExtension(closure, A, Owl.not(FLIES)))
          .as("a does not fly, when %s", description)
          .isTrue();
    }
  }
}
