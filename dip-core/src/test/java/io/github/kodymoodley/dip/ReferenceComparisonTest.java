package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kodymoodley.dip.reference.Reference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import uk.ac.manchester.cs.jfact.JFactFactory;

/// Compares the library with the reference reasoner, which follows the definitions step by step,
/// on small random knowledge bases. The test cases check answers known from the papers; this
/// checks that the library and the definitions also agree on random inputs.
class ReferenceComparisonTest {

  private static final int KNOWLEDGE_BASES = 80;
  private static final int QUERIES = 4;

  /// Fewer knowledge bases with assertions, because the reference reasoner tries every order of
  /// the individuals and every subset of the defaults for each one.
  private static final int KNOWLEDGE_BASES_WITH_ASSERTIONS = 40;

  /// Knowledge bases from [RandomKnowledgeBases#conflicts], and questions about each. These are
  /// where the stronger closures give different answers.
  private static final int CONFLICT_KNOWLEDGE_BASES = 60;

  private static final int CONFLICT_QUESTIONS = 6;

  private static final CheckedReasonerFactory HERMIT = CheckedReasonerFactory.hermit();

  /// An individual that no random knowledge base names.
  private static final OWLNamedIndividual NOT_NAMED = Owl.individual("notNamed");

  static IntStream seeds() {
    return RandomKnowledgeBases.seeds(KNOWLEDGE_BASES);
  }

  static IntStream conflictSeeds() {
    return RandomKnowledgeBases.seeds(CONFLICT_KNOWLEDGE_BASES);
  }

  /// Each seed for knowledge bases with assertions, on both ways of checking (see
  /// [ReasonerPath]).
  static Stream<Arguments> seedsWithAssertions() {
    return RandomKnowledgeBases.seeds(KNOWLEDGE_BASES_WITH_ASSERTIONS)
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
              .assertThat(reasoner.entailsStrictSubsumption(sub, sup))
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

  @ParameterizedTest(name = "seed {0}")
  @MethodSource("conflictSeeds")
  void theLibraryAndTheReferenceReasonerGiveTheSameAnswersWhereTheClosuresDiffer(int seed) {
    var random = new Random(seed);
    var ontology = RandomKnowledgeBases.conflicts(random);
    var reference = new Reference(ontology);
    var softly = new SoftAssertions();
    try (var reasoner = DefeasibleReasoner.of(KnowledgeBase.from(ontology))) {
      softly
          .assertThat(reasoner.isConsistent())
          .as("consistent")
          .isEqualTo(reference.isConsistent());
      if (reasoner.isConsistent()) {
        softly
            .assertThat(reasoner.ranking().ranks().stream().map(TestCases::asAxioms).toList())
            .as("ranks")
            .isEqualTo(reference.ranks());
        for (var question : RandomKnowledgeBases.conflictQuestions(random, CONFLICT_QUESTIONS)) {
          for (Closure closure : Closure.values()) {
            softly
                .assertThat(reasoner.entailsDefault(closure, question.sub(), question.sup()))
                .as("%s |~ %s in %s", question.sub(), question.sup(), closure)
                .isEqualTo(
                    reference.entailsDefault(
                        TestCases.nameOf(closure), question.sub(), question.sup()));
          }
        }
      }
    }
    softly.assertAll();
  }

  /// The library with JFact as its classical reasoner, and the reference reasoner with HermiT. A
  /// wrong classical answer from either reasoner shows up as a difference here, where it would
  /// mislead the library and the reference reasoner the same way if both used one reasoner.
  @ParameterizedTest(name = "seed {0}")
  @MethodSource("conflictSeeds")
  void theLibraryOnJFactAndTheReferenceOnHermitGiveTheSameAnswers(int seed) {
    var random = new Random(seed);
    boolean conflicts = seed % 2 == 0;
    var ontology =
        conflicts ? RandomKnowledgeBases.conflicts(random) : RandomKnowledgeBases.mixed(random);
    var kb = KnowledgeBase.from(ontology);
    var reference = new Reference(ontology);
    // JFact refuses questions that use a role or class the knowledge base never mentions. This
    // axiom always holds, so it changes no answer, but it mentions all of them.
    List<OWLAxiom> strict = new ArrayList<>(kb.strictAxioms());
    strict.add(RandomKnowledgeBases.mentioningEveryName());
    var forJFact = KnowledgeBase.of(strict, kb.defaults(), kb.assertions());
    var softly = new SoftAssertions();
    try (var reasoner =
        DefeasibleReasoner.builder(forJFact).classicalReasoner(new JFactFactory()).build()) {
      softly
          .assertThat(reasoner.isConsistent())
          .as("consistent")
          .isEqualTo(reference.isConsistent());
      if (reasoner.isConsistent()) {
        List<RandomKnowledgeBases.ConceptQuestion> questions =
            conflicts
                ? RandomKnowledgeBases.conflictQuestions(random, CONFLICT_QUESTIONS)
                : IntStream.range(0, QUERIES)
                    .mapToObj(_ ->
                        new RandomKnowledgeBases.ConceptQuestion(
                            RandomKnowledgeBases.leftSide(random, kb),
                            RandomKnowledgeBases.rightSide(random, kb)))
                    .toList();
        for (var question : questions) {
          for (Closure closure : Closure.values()) {
            softly
                .assertThat(reasoner.entailsDefault(closure, question.sub(), question.sup()))
                .as("%s |~ %s in %s", question.sub(), question.sup(), closure)
                .isEqualTo(
                    reference.entailsDefault(
                        TestCases.nameOf(closure), question.sub(), question.sup()));
          }
        }
      }
    }
    softly.assertAll();
  }

  /// The comparison above is only as strong as its questions. These counts of the answer
  /// patterns (preferential, rational, basic relevant, minimal relevant, lexicographic) make sure
  /// that its questions keep telling the stronger closures apart. It always uses the seeds from 0,
  /// not [RandomKnowledgeBases#seeds], because the counts were measured on them.
  @Test
  void theConflictQuestionsTellTheStrongerClosuresApart() {
    Map<String, Integer> patterns = new TreeMap<>();
    for (int seed = 0; seed < CONFLICT_KNOWLEDGE_BASES; seed++) {
      var random = new Random(seed);
      try (var reasoner =
          DefeasibleReasoner.of(KnowledgeBase.from(RandomKnowledgeBases.conflicts(random)))) {
        if (reasoner.isConsistent()) {
          for (var question : RandomKnowledgeBases.conflictQuestions(random, CONFLICT_QUESTIONS)) {
            patterns.merge(answerPattern(reasoner, question), 1, Integer::sum);
          }
        }
      }
    }
    assertThat(patterns)
        .as("answer patterns")
        .hasEntrySatisfying("00111", n -> assertThat(n).isGreaterThanOrEqualTo(20))
        .hasEntrySatisfying("00011", n -> assertThat(n).isGreaterThanOrEqualTo(1))
        .hasEntrySatisfying("00001", n -> assertThat(n).isGreaterThanOrEqualTo(3));
  }

  private static String answerPattern(
      DefeasibleReasoner reasoner, RandomKnowledgeBases.ConceptQuestion question) {
    StringBuilder pattern = new StringBuilder();
    for (Closure closure : Closure.values()) {
      pattern.append(reasoner.entailsDefault(closure, question.sub(), question.sup()) ? '1' : '0');
    }
    return pattern.toString();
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
          if (path == ReasonerPath.WITH_NOMINALS) {
            softly
                .assertThat(
                    unmatched(
                        reasoner.ranking().strictAxioms(),
                        reasoner.extensions(closure),
                        reference.extensions(name)))
                .as("extensions in %s that the reference does not have", closure)
                .isEmpty();
          }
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

  /// The library's extensions that are not equivalent to any of the reference's, and the other
  /// way round. Two extensions are equivalent when, given T*, each entails every assertion in
  /// the other: the library and the reference write the defaults an individual gets in
  /// different ways.
  private static List<String> unmatched(
      Set<OWLAxiom> strictAxioms, List<Set<OWLAxiom>> library, Set<Set<OWLAxiom>> reference) {
    List<Set<OWLAxiom>> fromReference = List.copyOf(reference);
    List<String> found = new ArrayList<>();
    for (Set<OWLAxiom> extension : library) {
      if (fromReference.stream().noneMatch(r -> equivalent(strictAxioms, extension, r))) {
        found.add("library " + extension);
      }
    }
    for (Set<OWLAxiom> extension : fromReference) {
      if (library.stream().noneMatch(l -> equivalent(strictAxioms, l, extension))) {
        found.add("reference " + extension);
      }
    }
    return found;
  }

  private static boolean equivalent(
      Set<OWLAxiom> strictAxioms, Set<OWLAxiom> one, Set<OWLAxiom> other) {
    return entailsAll(strictAxioms, one, other) && entailsAll(strictAxioms, other, one);
  }

  /// Whether T* and `premises` entail every assertion in `conclusions`. A class assertion C(a)
  /// follows when `{a} ⊓ ¬C` is unsatisfiable; any other assertion must be among the premises.
  private static boolean entailsAll(
      Set<OWLAxiom> strictAxioms, Set<OWLAxiom> premises, Set<OWLAxiom> conclusions) {
    List<OWLAxiom> all = new ArrayList<>(strictAxioms);
    all.addAll(premises);
    try (var checker = EntailmentChecker.of(HERMIT, all)) {
      for (OWLAxiom conclusion : conclusions) {
        boolean follows =
            switch (conclusion) {
              case OWLClassAssertionAxiom a when a.getIndividual().isNamed() ->
                  !checker.isSatisfiable(
                      Owl.and(
                          Owl.DF.getOWLObjectOneOf(a.getIndividual()),
                          Owl.not(a.getClassExpression())));
              default -> premises.contains(conclusion);
            };
        if (!follows) {
          return false;
        }
      }
      return true;
    }
  }
}
