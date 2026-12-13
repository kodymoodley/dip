package io.github.kodymoodley.dip;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.kodymoodley.dip.TestCases.TestCase;
import io.github.kodymoodley.dip.reference.ManchesterParser;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.OWLClassExpression;

/// Checks every query in `test-cases/`, in all five closures, against the expected answers,
/// which come from the papers (test-cases/README.md).
class ClosureTestCasesTest {

  static Stream<TestCase> consistentCasesWithQueries() {
    return TestCases.all()
        .filter(c -> c.expected().get("consistent").asBoolean() && c.expected().has("entailments"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithQueries")
  void everyQueryHasTheExpectedAnswerInEveryClosure(TestCase testCase) {
    var softly = new SoftAssertions();
    try (var reasoner = DefeasibleReasoner.of(KnowledgeBase.from(testCase.ontology()))) {
      for (JsonNode entailment : testCase.expected().get("entailments")) {
        String query = entailment.get("query").asText();
        ManchesterParser.Query parsed = testCase.parser().query(query);
        OWLClassExpression sub = parsed.sub();
        OWLClassExpression sup = parsed.sup();
        for (Closure closure : Closure.values()) {
          boolean expected = entailment.get("expected").get(TestCases.nameOf(closure)).asBoolean();
          boolean actual =
              parsed.defeasible()
                  ? reasoner.entailsDefault(closure, sub, sup)
                  : reasoner.entailsStrictSubsumption(sub, sup);
          softly.assertThat(actual).as("'%s' in %s", query, closure).isEqualTo(expected);
        }
      }
    }
    softly.assertAll();
  }
}
