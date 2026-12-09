package io.github.kodymoodley.dip;

import io.github.kodymoodley.dip.reference.Reference;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// Compares the library with the reference reasoner, which follows the definitions step by step,
/// on small random knowledge bases. The test cases check answers known from the papers; this
/// checks that the library and the definitions also agree on random inputs.
class ReferenceComparisonTest {

  private static final int KNOWLEDGE_BASES = 80;
  private static final int QUERIES = 4;

  /// Fewer knowledge bases with assertions, because the reference reasoner tries every order of
  /// the individuals and every subset of the defaults for each one.
  private static final int KNOWLEDGE_BASES_WITH_ASSERTIONS = 40;

  /// An individual that no random knowledge base names.
  private static final OWLNamedIndividual NOT_NAMED = Owl.individual("notNamed");

  static IntStream seeds() {
    return IntStream.range(0, KNOWLEDGE_BASES);
  }

  /// Each seed for knowledge bases with assertions, on both ways of checking (see
  /// [ReasonerPath]).
  static Stream<Arguments> seedsWithAssertions() {
    return IntStream.range(0, KNOWLEDGE_BASES_WITH_ASSERTIONS)
        .boxed()
        .flatMap(seed -> Stream.of(ReasonerPath.values()).map(path -> Arguments.of(seed, path)));
  }

  @ParameterizedTest(name = "seed {0}")
  @MethodSource("seeds")
  void theLibraryAndTheReferenceReasonerGiveTheSameAnswers(int seed) {
    var random = new Random(seed);
    var ontology = RandomKnowledgeBases.taxonomyOrMixed(seed, random);
    var kb = KnowledgeBase.from(ontology);
    var reference = new Reference(ontology);
    var softly = new SoftAssertions();
    try (var reasoner = DefeasibleReasoner.of(kb)) {
      softly
          .assertThat(reasoner.isConsistent())
          .as("consistent")
          .isEqualTo(reference.isConsistent());
      if (reasoner.isConsistent()) {
        softly
            .assertThat(reasoner.ranking().ranks().stream().map(TestCases::asAxioms).toList())
            .as("ranks")
            .isEqualTo(reference.ranks());
        for (int q = 0; q < QUERIES; q++) {
          OWLClassExpression sub = RandomKnowledgeBases.leftSide(random, kb);
          OWLClassExpression sup = RandomKnowledgeBases.rightSide(random, kb);
          softly
              .assertThat(reasoner.entailsSubsumption(sub, sup))
              .as("%s SubClassOf %s", sub, sup)
              .isEqualTo(reference.entailsSubsumption(sub, sup));
          for (Closure closure : Closure.values()) {
            softly
                .assertThat(reasoner.entailsDefault(closure, sub, sup))
                .as("%s |~ %s in %s", sub, sup, closure)
                .isEqualTo(reference.entailsDefault(TestCases.nameOf(closure), sub, sup));
          }
        }
        // A separate source of random numbers, so that the questions above stay the same.
        OWLAxiom question = RandomKnowledgeBases.classQuestion(new Random(~seed), kb);
        for (Closure closure : Closure.values()) {
          softly
              .assertThat(reasoner.entails(closure, question))
              .as("%s in %s", question, closure)
              .isEqualTo(reference.entails(TestCases.nameOf(closure), question));
        }
      }
    }
    softly.assertAll();
  }

  @ParameterizedTest(name = "seed {0}, {1}")
  @MethodSource("seedsWithAssertions")
  void theLibraryAndTheReferenceReasonerGiveTheSameAnswersAboutIndividuals(
      int seed, ReasonerPath path) {
    var random = new Random(seed);
    var ontology = RandomKnowledgeBases.withAssertions(seed, random);
    var kb = KnowledgeBase.from(ontology);
    var reference = new Reference(ontology);
    List<OWLNamedIndividual> individuals = Extensions.individualsOf(kb.assertions());
    var softly = new SoftAssertions();
    try (var reasoner = path.reasonerFor(kb)) {
      softly
          .assertThat(reasoner.isConsistent())
          .as("consistent")
          .isEqualTo(reference.isConsistent());
      if (reasoner.isConsistent()) {
        for (Closure closure : TestCases.CLOSURES_FOR_INDIVIDUALS) {
          String name = TestCases.nameOf(closure);
          softly
              .assertThat(reasoner.extensions(closure))
              .as("extensions in %s", closure)
              .hasSize(reference.extensionCount(name));
          // A separate source of random numbers, so that the questions below stay the same.
          OWLAxiom question =
              RandomKnowledgeBases.individualQuestion(new Random(~seed), individuals, kb);
          softly
              .assertThat(reasoner.entails(closure, question))
              .as("%s in %s", question, closure)
              .isEqualTo(reference.entails(name, question));
          for (int q = 0; q < QUERIES; q++) {
            OWLNamedIndividual individual = RandomKnowledgeBases.pick(random, individuals);
            OWLClassExpression concept = RandomKnowledgeBases.rightSide(random, kb);
            OWLClassExpression aboutAnother = RandomKnowledgeBases.aboutAnIndividual(random);
            softly
                .assertThat(
                    reasoner.entailsInstanceInEveryExtension(closure, individual, aboutAnother))
                .as("%s : %s in every extension in %s", individual, aboutAnother, closure)
                .isEqualTo(
                    reference.entailsInstanceInEveryExtension(name, individual, aboutAnother));
            softly
                .assertThat(reasoner.entailsInstanceInEveryExtension(closure, individual, concept))
                .as("%s : %s in every extension in %s", individual, concept, closure)
                .isEqualTo(reference.entailsInstanceInEveryExtension(name, individual, concept));
            softly
                .assertThat(reasoner.entailsInstanceInSomeExtension(closure, individual, concept))
                .as("%s : %s in some extension in %s", individual, concept, closure)
                .isEqualTo(reference.entailsInstanceInSomeExtension(name, individual, concept));
            // The random knowledge bases have no nominals, so an individual that the assertions
            // do not name is answered like owl:Thing (docs/algorithms.md, Section 7).
            softly
                .assertThat(reasoner.entailsInstanceInEveryExtension(closure, NOT_NAMED, concept))
                .as("%s : %s in every extension in %s", NOT_NAMED, concept, closure)
                .isEqualTo(reference.entailsDefault(name, Owl.THING, concept));
          }
        }
      }
    }
    softly.assertAll();
  }
}
