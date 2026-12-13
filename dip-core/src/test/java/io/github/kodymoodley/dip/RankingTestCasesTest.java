package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.kodymoodley.dip.TestCases.TestCase;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.OWLAxiom;

/// Checks consistency, the ranking and concept ranks against the expected answers in
/// `test-cases/`, which come from the papers (test-cases/README.md).
class RankingTestCasesTest {

  private static final CheckedReasonerFactory HERMIT = CheckedReasonerFactory.hermit();

  static Stream<TestCase> allCases() {
    return TestCases.all();
  }

  static Stream<TestCase> consistentCasesWithARanking() {
    return TestCases.all()
        .filter(c -> c.expected().get("consistent").asBoolean() && c.expected().has("ranking"));
  }

  static Stream<TestCase> consistentCasesWithConceptRanks() {
    return TestCases.all()
        .filter(
            c -> c.expected().get("consistent").asBoolean() && c.expected().has("conceptRanks"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("allCases")
  void consistencyIsAsExpected(TestCase testCase) {
    try (var ranked = rank(testCase)) {
      assertThat(ranked.isConsistent())
          .isEqualTo(testCase.expected().get("consistent").asBoolean());
    }
  }

  /// The defaults of infinite rank are found pass by pass, but are listed in the order of the
  /// knowledge base, so that a saved ranking reads back equal.
  @ParameterizedTest(name = "{0}")
  @MethodSource("allCases")
  void theDefaultsOfInfiniteRankAreInTheOrderOfTheKnowledgeBase(TestCase testCase) {
    var kb = KnowledgeBase.from(testCase.ontology());
    try (var ranked = RankedKnowledgeBase.of(kb, HERMIT)) {
      List<Default> infinite = List.copyOf(ranked.ranking().infiniteRank());
      assertThat(infinite).isEqualTo(Ordered.intersection(kb.defaults(), infinite));
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithARanking")
  void theRankingIsAsExpected(TestCase testCase) {
    JsonNode expected = testCase.expected().get("ranking");
    List<Set<OWLAxiom>> expectedRanks = new ArrayList<>();
    for (JsonNode rank : expected.get("ranks")) {
      expectedRanks.add(testCase.parser().subClassAxioms(rank));
    }
    try (var ranked = rank(testCase)) {
      List<Set<OWLAxiom>> actualRanks =
          ranked.ranking().ranks().stream().map(TestCases::asAxioms).toList();
      assertThat(actualRanks).as("ranks").isEqualTo(expectedRanks);
      assertThat(TestCases.asAxioms(ranked.ranking().infiniteRank()))
          .as("infinite rank")
          .isEqualTo(testCase.parser().subClassAxioms(expected.get("infinite")));
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithConceptRanks")
  void conceptRanksAreAsExpected(TestCase testCase) {
    try (var ranked = rank(testCase)) {
      for (Map.Entry<String, JsonNode> entry :
          testCase.expected().get("conceptRanks").properties()) {
        Rank expected = expectedRank(entry.getValue());
        assertThat(ranked.rankOf(testCase.parser().concept(entry.getKey())))
            .as("rank of %s", entry.getKey())
            .isEqualTo(expected);
      }
    }
  }

  private static RankedKnowledgeBase rank(TestCase testCase) {
    return RankedKnowledgeBase.of(KnowledgeBase.from(testCase.ontology()), HERMIT);
  }

  /// The rank a test case expects: a number, or the text `infinite`. Anything else is a mistake
  /// in the test case, not an infinite rank.
  private static Rank expectedRank(JsonNode value) {
    if (value.isInt()) {
      return new Rank.Finite(value.asInt());
    }
    if (value.asText().equals("infinite")) {
      return new Rank.Infinite();
    }
    throw new IllegalArgumentException("A rank must be a number or \"infinite\": " + value);
  }
}
