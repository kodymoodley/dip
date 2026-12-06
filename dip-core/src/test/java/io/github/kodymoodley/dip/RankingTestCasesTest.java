package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.kodymoodley.dip.TestCases.TestCase;
import io.github.kodymoodley.dip.reference.ManchesterParser;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.model.OWLAxiom;

/// Checks consistency, the ranking and concept ranks against the expected answers in
/// `test-cases/`, which come from the papers (test-cases/README.md).
class RankingTestCasesTest {

  private static final CheckedReasonerFactory HERMIT =
      CheckedReasonerFactory.check(new ReasonerFactory());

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

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithARanking")
  void theRankingIsAsExpected(TestCase testCase) {
    JsonNode expected = testCase.expected().get("ranking");
    List<Set<OWLAxiom>> expectedRanks = new ArrayList<>();
    expected.get("ranks").forEach(rank -> expectedRanks.add(axioms(testCase.parser(), rank)));
    try (var ranked = rank(testCase)) {
      List<Set<OWLAxiom>> actualRanks =
          ranked.ranking().ranks().stream().map(this::axioms).toList();
      assertThat(actualRanks).as("ranks").isEqualTo(expectedRanks);
      assertThat(axioms(ranked.ranking().infiniteRank()))
          .as("infinite rank")
          .isEqualTo(axioms(testCase.parser(), expected.get("infinite")));
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithConceptRanks")
  void conceptRanksAreAsExpected(TestCase testCase) {
    try (var ranked = rank(testCase)) {
      for (Map.Entry<String, JsonNode> entry :
          testCase.expected().get("conceptRanks").properties()) {
        Rank expected =
            entry.getValue().isInt()
                ? new Rank.Finite(entry.getValue().asInt())
                : new Rank.Infinite();
        assertThat(ranked.rankOf(testCase.parser().concept(entry.getKey())))
            .as("rank of %s", entry.getKey())
            .isEqualTo(expected);
      }
    }
  }

  private static RankedKnowledgeBase rank(TestCase testCase) {
    return RankedKnowledgeBase.of(KnowledgeBase.from(testCase.ontology()), HERMIT);
  }

  private Set<OWLAxiom> axioms(List<Default> defaults) {
    Set<OWLAxiom> result = new HashSet<>();
    for (Default d : defaults) {
      result.add(d.asSubClassOf());
    }
    return result;
  }

  private static Set<OWLAxiom> axioms(ManchesterParser parser, JsonNode texts) {
    Set<OWLAxiom> result = new HashSet<>();
    for (JsonNode text : texts) {
      result.add(parser.subClassAxiom(text.asText()));
    }
    return result;
  }
}
