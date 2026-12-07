package io.github.kodymoodley.dip;

import io.github.kodymoodley.dip.reference.Reference;
import java.util.Random;
import java.util.stream.IntStream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.OWLClassExpression;

/// Compares the library with the reference reasoner, which follows the definitions step by step,
/// on small random knowledge bases. The test cases check answers known from the papers; this
/// checks that the library and the definitions also agree on random inputs.
class ReferenceComparisonTest {

  private static final int KNOWLEDGE_BASES = 80;
  private static final int QUERIES = 4;

  static IntStream seeds() {
    return IntStream.range(0, KNOWLEDGE_BASES);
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
      }
    }
    softly.assertAll();
  }
}
