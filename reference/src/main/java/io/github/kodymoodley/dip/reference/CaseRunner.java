package io.github.kodymoodley.dip.reference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.expression.ShortFormEntityChecker;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.util.BidirectionalShortFormProviderAdapter;
import org.semanticweb.owlapi.util.SimpleShortFormProvider;
import org.semanticweb.owlapi.util.mansyntax.ManchesterOWLSyntaxParser;

/// Checks every expectation in a test-case folder against [ReferenceReasoner].
///
/// Usage: `CaseRunner <test-cases-dir> [case-id ...]`. Exits with status 1 if any check fails.
public final class CaseRunner {

  private static final IRI DEFEASIBLE = IRI.create("http://cair.org.za/defeasible");

  /// The closures, weakest first. Each one contains the one before it (TOCL Lemma 4 and
  /// Section 5 for the first step, RelC Propositions 2 and 5 for the others).
  private static final List<String> CLOSURES =
      List.of("preferential", "rational", "basicRelevant", "minimalRelevant", "lexicographic");

  /// The closures that draw conclusions about individuals, by the names the test cases use.
  private static final List<String> ABOX_CLOSURES =
      List.of("rational", "basicRelevant", "minimalRelevant", "lexicographic");

  private final List<String> failures = new ArrayList<>();
  private int checks;

  public static void main(String[] args) throws IOException, OWLOntologyCreationException {
    CaseRunner runner = new CaseRunner();
    runner.runFolder(Path.of(args[0]), Set.copyOf(List.of(args).subList(1, args.length)));
    System.out.printf("%n%d checks, %d failed%n", runner.checks, runner.failures.size());
    runner.failures.forEach(f -> System.out.println("FAIL " + f));
    System.exit(runner.failures.isEmpty() ? 0 : 1);
  }

  /// Checks every case in `folder` and returns the failed checks, one line each. An empty list
  /// means every expectation holds.
  static List<String> failures(Path folder) throws IOException, OWLOntologyCreationException {
    CaseRunner runner = new CaseRunner();
    runner.runFolder(folder, Set.of());
    return List.copyOf(runner.failures);
  }

  /// Checks the cases in `folder` whose id is in `only`, or every case when `only` is empty.
  private void runFolder(Path folder, Set<String> only)
      throws IOException, OWLOntologyCreationException {
    try (Stream<Path> files = Files.list(folder)) {
      for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
        JsonNode testCase = new ObjectMapper().readTree(file.toFile());
        if (only.isEmpty() || only.contains(testCase.get("id").asText())) {
          run(folder, testCase);
        }
      }
    }
  }

  private void run(Path folder, JsonNode testCase) throws OWLOntologyCreationException {
    String id = testCase.get("id").asText();
    long start = System.nanoTime();
    OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
    OWLOntology ontology =
        manager.loadOntologyFromOntologyDocument(
            folder.resolve(testCase.get("ontology").asText()).toFile());
    Parser parser = new Parser(ontology);
    ReferenceReasoner reasoner =
        new ReferenceReasoner(KnowledgeBase.from(ontology, DEFEASIBLE), new Classical());
    OWLDataFactory df = manager.getOWLDataFactory();

    boolean consistent = reasoner.consistent();
    check(id, "consistent", testCase.get("consistent").asBoolean(), consistent);
    if (consistent) {
      if (testCase.has("ranking")) {
        checkRanking(id, testCase.get("ranking"), reasoner, parser, df);
      }
      testCase
          .path("conceptRanks")
          .properties()
          .forEach(e ->
              check(
                  id,
                  "rank of " + e.getKey(),
                  e.getValue().asText(),
                  describe(reasoner.conceptRank(parser.concept(e.getKey())))));
      for (JsonNode entailment : testCase.path("entailments")) {
        checkEntailment(id, entailment, reasoner, parser);
        checkAsIndividual(id, entailment, reasoner, parser);
      }
      if (testCase.has("abox")) {
        checkAbox(id, testCase.get("abox"), reasoner, parser);
      }
    }
    System.out.printf("%-34s %6d ms%n", id, (System.nanoTime() - start) / 1_000_000);
  }

  private void checkRanking(
      String id, JsonNode expected, ReferenceReasoner reasoner, Parser parser, OWLDataFactory df) {
    List<Set<OWLAxiom>> expectedRanks = new ArrayList<>();
    expected.get("ranks").forEach(rank -> expectedRanks.add(parser.axioms(rank)));
    List<Set<OWLAxiom>> actualRanks =
        reasoner.ranking().ranks().stream().map(rank -> axioms(rank, df)).toList();
    check(id, "ranks", expectedRanks, actualRanks);
    check(
        id,
        "infinite rank",
        parser.axioms(expected.get("infinite")),
        axioms(reasoner.ranking().infinite(), df));
  }

  /// Checks one query in every closure. Every query must give an expected answer for all five
  /// closures, and both the expected and the computed answers must respect the strength order
  /// in [#CLOSURES]: a query that holds in one closure holds in every later one.
  private void checkEntailment(
      String id, JsonNode entailment, ReferenceReasoner reasoner, Parser parser) {
    String query = entailment.get("query").asText();
    boolean defeasible = query.contains("|~");
    String[] sides = defeasible ? query.split("\\|~") : query.split(" SubClassOf ");
    OWLClassExpression sub = parser.concept(sides[0].strip());
    OWLClassExpression sup = parser.concept(sides[1].strip());
    JsonNode expected = entailment.get("expected");
    checkNames(id, "'" + query + "' expected", expected, CLOSURES);

    List<Boolean> expectedAnswers = new ArrayList<>();
    List<Boolean> actualAnswers = new ArrayList<>();
    for (String closure : CLOSURES) {
      boolean actual =
          defeasible ? closure(closure, reasoner).test(sub, sup) : reasoner.classical(sub, sup);
      expectedAnswers.add(expected.path(closure).asBoolean());
      actualAnswers.add(actual);
      check(id, "'" + query + "' [" + closure + "]", expected.path(closure).asBoolean(), actual);
    }
    check(
        id,
        "'" + query + "' expected answers follow the strength order",
        true,
        ordered(expectedAnswers));
    check(
        id,
        "'" + query + "' computed answers follow the strength order",
        true,
        ordered(actualAnswers));
  }

  private static BiPredicate<OWLClassExpression, OWLClassExpression> closure(
      String name, ReferenceReasoner reasoner) {
    return switch (name) {
      case "preferential" -> reasoner::preferential;
      case "rational" -> reasoner::rational;
      case "basicRelevant" -> (c, d) -> reasoner.relevant(c, d, false);
      case "minimalRelevant" -> (c, d) -> reasoner.relevant(c, d, true);
      case "lexicographic" -> reasoner::lexicographic;
      default -> throw new IllegalArgumentException("Unknown closure " + name);
    };
  }

  /// True when no `true` is followed by a `false`.
  private static boolean ordered(List<Boolean> answers) {
    for (int i = 1; i < answers.size(); i++) {
      if (answers.get(i - 1) && !answers.get(i)) {
        return false;
      }
    }
    return true;
  }

  /// Checks the ABox expectations for every closure in [#ABOX_CLOSURES]. Each count and each
  /// instance must name all of them. The strength order is not checked, because it does not
  /// hold for individuals (case `abox-strength-order-fails`).
  private void checkAbox(String id, JsonNode abox, ReferenceReasoner reasoner, Parser parser) {
    Map<String, Set<Set<OWLAxiom>>> extensions = new LinkedHashMap<>();
    ABOX_CLOSURES.forEach(name -> extensions.put(name, reasoner.extensions(aboxClosure(name))));
    checkNames(id, "extensions", abox.get("extensions"), ABOX_CLOSURES);
    extensions.forEach((name, found) ->
        check(
            id,
            "number of extensions [" + name + "]",
            abox.get("extensions").path(name).asInt(),
            found.size()));
    for (JsonNode instance : abox.get("instances")) {
      OWLNamedIndividual individual = parser.individual(instance.get("individual").asText());
      OWLClassExpression concept = parser.concept(instance.get("class").asText());
      String label = instance.get("individual").asText() + " : " + instance.get("class").asText();
      checkNames(id, label + " inEvery", instance.get("inEvery"), ABOX_CLOSURES);
      checkNames(id, label + " inSome", instance.get("inSome"), ABOX_CLOSURES);
      extensions.forEach((name, found) -> {
        boolean every = instance.get("inEvery").path(name).asBoolean();
        boolean some = instance.get("inSome").path(name).asBoolean();
        check(
            id,
            label + " in every extension [" + name + "]",
            every,
            found.stream().allMatch(e -> reasoner.instanceIn(e, individual, concept)));
        check(
            id,
            label + " in some extension [" + name + "]",
            some,
            found.stream().anyMatch(e -> reasoner.instanceIn(e, individual, concept)));
        check(
            id,
            label + " expected: in every extension implies in some [" + name + "]",
            true,
            !every || some);
      });
    }
  }

  /// An individual x with only the assertion C(x) must get exactly the conclusions D(x) for
  /// which `C |~ D` holds (docs/algorithms.md, Section 7). Checked for every defeasible query
  /// whose left-hand side is satisfiable, against the expected answers of the query.
  private void checkAsIndividual(
      String id, JsonNode entailment, ReferenceReasoner reasoner, Parser parser) {
    String query = entailment.get("query").asText();
    if (!query.contains("|~")) {
      return;
    }
    String[] sides = query.split("\\|~");
    OWLClassExpression sub = parser.concept(sides[0].strip());
    OWLClassExpression sup = parser.concept(sides[1].strip());
    if (reasoner.conceptRank(sub) instanceof ReferenceReasoner.ConceptRank.Infinite) {
      return;
    }
    OWLDataFactory df = parser.dataFactory();
    OWLNamedIndividual x = df.getOWLNamedIndividual(IRI.create("urn:dip:test:x"));
    ReferenceReasoner single = reasoner.withAbox(Set.of(df.getOWLClassAssertionAxiom(sub, x)));
    ABOX_CLOSURES.forEach(name ->
        check(
            id,
            "'" + query + "' for an individual [" + name + "]",
            entailment.get("expected").path(name).asBoolean(),
            single.extensions(aboxClosure(name)).stream()
                .allMatch(e -> single.instanceIn(e, x, sup))));
  }

  private void checkNames(String id, String what, JsonNode object, List<String> names) {
    check(
        id,
        what + " names exactly " + names,
        Set.copyOf(names),
        object.properties().stream().map(Map.Entry::getKey).collect(Collectors.toSet()));
  }

  private static ReferenceReasoner.AboxClosure aboxClosure(String name) {
    return switch (name) {
      case "rational" -> ReferenceReasoner.AboxClosure.RATIONAL;
      case "basicRelevant" -> ReferenceReasoner.AboxClosure.BASIC_RELEVANT;
      case "minimalRelevant" -> ReferenceReasoner.AboxClosure.MINIMAL_RELEVANT;
      case "lexicographic" -> ReferenceReasoner.AboxClosure.LEXICOGRAPHIC;
      default -> throw new IllegalArgumentException("Unknown ABox closure " + name);
    };
  }

  private static Set<OWLAxiom> axioms(List<Default> defaults, OWLDataFactory df) {
    Set<OWLAxiom> result = new HashSet<>();
    defaults.forEach(d -> result.add(d.asSubClassOf(df)));
    return result;
  }

  private static String describe(ReferenceReasoner.ConceptRank rank) {
    return switch (rank) {
      case ReferenceReasoner.ConceptRank.Finite(int value) -> Integer.toString(value);
      case ReferenceReasoner.ConceptRank.Infinite() -> "infinite";
    };
  }

  private void check(String id, String what, Object expected, Object actual) {
    checks++;
    if (!expected.equals(actual)) {
      failures.add(id + ": " + what + ": expected " + expected + ", got " + actual);
    }
  }

  /// Parses Manchester syntax against the names used in one test ontology.
  private static final class Parser {
    private final ManchesterOWLSyntaxParser parser = OWLManager.createManchesterParser();
    private final OWLOntology ontology;

    Parser(OWLOntology ontology) {
      this.ontology = ontology;
      OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
      var shortForms =
          new BidirectionalShortFormProviderAdapter(
              Set.of(ontology), new SimpleShortFormProvider());
      shortForms.add(df.getOWLThing());
      shortForms.add(df.getOWLNothing());
      parser.setOWLEntityChecker(new ShortFormEntityChecker(shortForms));
      parser.setDefaultOntology(ontology);
    }

    OWLDataFactory dataFactory() {
      return ontology.getOWLOntologyManager().getOWLDataFactory();
    }

    OWLClassExpression concept(String text) {
      parser.setStringToParse(text);
      return parser.parseClassExpression();
    }

    /// Each text is `C SubClassOf D`. Both sides are parsed as class expressions because the
    /// Manchester axiom parser rejects a left-hand side that starts with `not`.
    Set<OWLAxiom> axioms(JsonNode texts) {
      OWLDataFactory df = ontology.getOWLOntologyManager().getOWLDataFactory();
      Set<OWLAxiom> result = new HashSet<>();
      for (JsonNode text : texts) {
        String[] sides = text.asText().split(" SubClassOf ");
        result.add(df.getOWLSubClassOfAxiom(concept(sides[0]), concept(sides[1])));
      }
      return result;
    }

    OWLNamedIndividual individual(String name) {
      return ontology
          .individualsInSignature()
          .filter(i -> i.getIRI().getRemainder().orElse("").equals(name))
          .findFirst()
          .orElseThrow(() -> new IllegalArgumentException("Unknown individual " + name));
    }
  }
}
