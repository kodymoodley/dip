package io.github.kodymoodley.dip;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.kodymoodley.dip.TestCases.TestCase;
import io.github.kodymoodley.dip.reference.ManchesterParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// Checks the answers about individuals in `test-cases/` against the expected answers
/// (test-cases/README.md; docs/algorithms.md, Section 7).
class AboxTestCasesTest {

  /// The individual of [#anIndividualWithOneAssertionGetsTheAnswersOfItsConcept]. Its name is
  /// not used by any case.
  private static final OWLNamedIndividual X =
      Owl.DF.getOWLNamedIndividual(IRI.create("urn:dip:test:x"));

  static Stream<TestCase> consistentCasesWithAssertions() {
    return consistentCases().filter(c -> c.expected().has("abox"));
  }

  static Stream<TestCase> consistentCasesWithQueries() {
    return consistentCases().filter(c -> c.expected().has("entailments"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithAssertions")
  void eachClosureHasTheExpectedNumberOfExtensions(TestCase testCase) {
    JsonNode expected = testCase.expected().get("abox").get("extensions");
    var softly = new SoftAssertions();
    try (var reasoner = DefeasibleReasoner.of(KnowledgeBase.from(testCase.ontology()))) {
      for (Closure closure : TestCases.CLOSURES_FOR_INDIVIDUALS) {
        softly
            .assertThat(reasoner.extensions(closure))
            .as("extensions in %s", closure)
            .hasSize(expected.get(TestCases.nameOf(closure)).asInt());
      }
    }
    softly.assertAll();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithAssertions")
  void everyInstanceHasTheExpectedAnswersInEveryClosure(TestCase testCase) {
    var softly = new SoftAssertions();
    try (var reasoner = DefeasibleReasoner.of(KnowledgeBase.from(testCase.ontology()))) {
      for (JsonNode instance : testCase.expected().get("abox").get("instances")) {
        String name = instance.get("individual").asText();
        String className = instance.get("class").asText();
        OWLNamedIndividual individual = testCase.parser().individual(name);
        OWLClassExpression concept = testCase.parser().concept(className);
        for (Closure closure : TestCases.CLOSURES_FOR_INDIVIDUALS) {
          String closureName = TestCases.nameOf(closure);
          softly
              .assertThat(reasoner.entailsInstanceInEveryExtension(closure, individual, concept))
              .as("%s : %s in every extension in %s", name, className, closure)
              .isEqualTo(instance.get("inEvery").get(closureName).asBoolean());
          softly
              .assertThat(reasoner.entailsInstanceInSomeExtension(closure, individual, concept))
              .as("%s : %s in some extension in %s", name, className, closure)
              .isEqualTo(instance.get("inSome").get(closureName).asBoolean());
        }
      }
    }
    softly.assertAll();
  }

  /// An individual x with only the assertion C(x) is presumably D exactly when `C |~ D` holds
  /// in the same closure (docs/algorithms.md, Section 7). Checked for every defeasible query
  /// whose left side is satisfiable, against the expected answer of the query.
  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithQueries")
  void anIndividualWithOneAssertionGetsTheAnswersOfItsConcept(TestCase testCase) {
    var kb = KnowledgeBase.from(testCase.ontology());
    Map<OWLClassExpression, List<JsonNode>> queriesBySub = satisfiableDefeasibleQueries(testCase);
    var softly = new SoftAssertions();
    queriesBySub.forEach((sub, entailments) -> {
      var single =
          new KnowledgeBase(
              kb.strictAxioms(), kb.defaults(), Set.of(Owl.DF.getOWLClassAssertionAxiom(sub, X)));
      try (var reasoner = DefeasibleReasoner.of(single)) {
        for (JsonNode entailment : entailments) {
          String query = entailment.get("query").asText();
          OWLClassExpression sup = testCase.parser().query(query).sup();
          for (Closure closure : TestCases.CLOSURES_FOR_INDIVIDUALS) {
            softly
                .assertThat(reasoner.entailsInstanceInEveryExtension(closure, X, sup))
                .as("'%s' for an individual in %s", query, closure)
                .isEqualTo(entailment.get("expected").get(TestCases.nameOf(closure)).asBoolean());
          }
        }
      }
    });
    softly.assertAll();
  }

  private static Stream<TestCase> consistentCases() {
    return TestCases.all().filter(c -> c.expected().get("consistent").asBoolean());
  }

  /// The defeasible queries of the case with a satisfiable left side, grouped by that left side
  /// so that each group needs one reasoner.
  private static Map<OWLClassExpression, List<JsonNode>> satisfiableDefeasibleQueries(
      TestCase testCase) {
    Map<OWLClassExpression, List<JsonNode>> bySub = new LinkedHashMap<>();
    try (var reasoner = DefeasibleReasoner.of(KnowledgeBase.from(testCase.ontology()))) {
      for (JsonNode entailment : testCase.expected().get("entailments")) {
        ManchesterParser.Query query = testCase.parser().query(entailment.get("query").asText());
        if (query.defeasible() && reasoner.rankOf(query.sub()) instanceof Rank.Finite) {
          bySub.computeIfAbsent(query.sub(), _ -> new ArrayList<>()).add(entailment);
        }
      }
    }
    return bySub;
  }
}
