package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.util.OWLObjectDuplicator;

/// Changes to a knowledge base that must not change any answer: giving every class, property and
/// individual another name, listing the axioms in another order, and adding assertions about an
/// individual that nothing links to the others. Unlike the comparison with the reference
/// reasoner, these need no second implementation, so they also catch mistakes that the two
/// share. They use the random knowledge bases of [RandomKnowledgeBases].
class MetamorphicTest {

  private static final int KNOWLEDGE_BASES = 20;
  private static final int QUESTIONS = 4;
  private static final String RENAMED = "urn:renamed#";

  static IntStream seeds() {
    return RandomKnowledgeBases.seeds(KNOWLEDGE_BASES);
  }

  @ParameterizedTest(name = "seed {0}")
  @MethodSource("seeds")
  void renamingEveryNameKeepsEveryAnswer(int seed) {
    var random = new Random(seed);
    OWLOntology ontology =
        seed % 2 == 0
            ? RandomKnowledgeBases.conflicts(random)
            : RandomKnowledgeBases.taxonomy(random);
    OWLObjectDuplicator renamer = renamer(ontology);
    var softly = new SoftAssertions();
    try (var original = DefeasibleReasoner.of(KnowledgeBase.from(ontology));
        var renamed =
            DefeasibleReasoner.of(
                KnowledgeBase.from(
                    create(
                        ontology
                            .axioms()
                            .map(renamer::duplicateObject)
                            .map(OWLAxiom.class::cast)
                            .toList())))) {
      softly.assertThat(renamed.isConsistent()).isEqualTo(original.isConsistent());
      if (original.isConsistent()) {
        for (var question : RandomKnowledgeBases.conflictQuestions(random, QUESTIONS)) {
          OWLClassExpression sub = renamer.duplicateObject(question.sub());
          OWLClassExpression sup = renamer.duplicateObject(question.sup());
          for (Closure closure : Closure.values()) {
            softly
                .assertThat(renamed.entailsDefault(closure, sub, sup))
                .as("%s |~ %s in %s", question.sub(), question.sup(), closure)
                .isEqualTo(original.entailsDefault(closure, question.sub(), question.sup()));
          }
        }
      }
    }
    softly.assertAll();
  }

  @ParameterizedTest(name = "seed {0}")
  @MethodSource("seeds")
  void listingTheAxiomsInAnotherOrderKeepsEveryAnswer(int seed) {
    var random = new Random(seed);
    OWLOntology ontology = RandomKnowledgeBases.withAssertions(seed, random);
    List<OWLAxiom> shuffled = new ArrayList<>(ontology.axioms().toList());
    Collections.shuffle(shuffled, new Random(~seed));
    var kb = KnowledgeBase.from(ontology);
    var softly = new SoftAssertions();
    try (var original = DefeasibleReasoner.of(kb);
        var reordered = DefeasibleReasoner.of(KnowledgeBase.from(create(shuffled)))) {
      softly.assertThat(reordered.ranking()).isEqualTo(original.ranking());
      if (original.isConsistent()) {
        for (Closure closure : TestCases.CLOSURES_FOR_INDIVIDUALS) {
          softly.assertThat(reordered.extensions(closure)).isEqualTo(original.extensions(closure));
        }
      }
    }
    softly.assertAll();
  }

  @ParameterizedTest(name = "seed {0}")
  @MethodSource("seeds")
  void assertionsAboutAnUnlinkedIndividualKeepTheAnswersAboutTheOthers(int seed) {
    var random = new Random(seed);
    OWLOntology ontology = RandomKnowledgeBases.withAssertions(seed, random);
    var kb = KnowledgeBase.from(ontology);
    OWLNamedIndividual stranger = Owl.individual("stranger");
    List<OWLAxiom> withStranger = new ArrayList<>(ontology.axioms().toList());
    withStranger.add(
        Owl.DF.getOWLClassAssertionAxiom(RandomKnowledgeBases.concept(random), stranger));
    List<OWLNamedIndividual> individuals = Extensions.individualsOf(kb.assertions());
    var softly = new SoftAssertions();
    try (var original = DefeasibleReasoner.of(kb);
        var extended = DefeasibleReasoner.of(KnowledgeBase.from(create(withStranger)))) {
      if (original.isConsistent() && extended.isConsistent()) {
        for (int q = 0; q < QUESTIONS; q++) {
          OWLNamedIndividual individual = RandomKnowledgeBases.pick(random, individuals);
          OWLClassExpression concept = RandomKnowledgeBases.rightSide(random, kb);
          for (Closure closure : TestCases.CLOSURES_FOR_INDIVIDUALS) {
            softly
                .assertThat(extended.entailsInstanceInEveryExtension(closure, individual, concept))
                .as("%s : %s in every extension in %s", individual, concept, closure)
                .isEqualTo(original.entailsInstanceInEveryExtension(closure, individual, concept));
            softly
                .assertThat(extended.entailsInstanceInSomeExtension(closure, individual, concept))
                .as("%s : %s in some extension in %s", individual, concept, closure)
                .isEqualTo(original.entailsInstanceInSomeExtension(closure, individual, concept));
          }
        }
      }
    }
    softly.assertAll();
  }

  /// The speed-ups for individuals, clusters and the single-extension shortcut, are proved not to
  /// change any answer (docs/proofs.md, Section 3). This checks the proofs and their code.
  @ParameterizedTest(name = "seed {0}")
  @MethodSource("seeds")
  void switchingTheSpeedupsOffKeepsEveryAnswer(int seed) {
    var random = new Random(seed);
    var kb = KnowledgeBase.from(RandomKnowledgeBases.withAssertions(seed, random));
    List<OWLNamedIndividual> individuals = Extensions.individualsOf(kb.assertions());
    var softly = new SoftAssertions();
    try (var fast = DefeasibleReasoner.of(kb);
        var slow = DefeasibleReasoner.builder(kb).speedups(Speedups.OFF).build()) {
      if (fast.isConsistent()) {
        for (Closure closure : TestCases.CLOSURES_FOR_INDIVIDUALS) {
          softly
              .assertThat(fast.extensions(closure))
              .as("extensions in %s", closure)
              .containsExactlyInAnyOrderElementsOf(slow.extensions(closure));
          for (int q = 0; q < QUESTIONS; q++) {
            OWLNamedIndividual individual = RandomKnowledgeBases.pick(random, individuals);
            OWLClassExpression concept =
                random.nextBoolean()
                    ? RandomKnowledgeBases.rightSide(random, kb)
                    : RandomKnowledgeBases.aboutAnIndividual(random);
            softly
                .assertThat(fast.entailsInstanceInEveryExtension(closure, individual, concept))
                .as("%s : %s in every extension in %s", individual, concept, closure)
                .isEqualTo(slow.entailsInstanceInEveryExtension(closure, individual, concept));
            softly
                .assertThat(fast.entailsInstanceInSomeExtension(closure, individual, concept))
                .as("%s : %s in some extension in %s", individual, concept, closure)
                .isEqualTo(slow.entailsInstanceInSomeExtension(closure, individual, concept));
          }
        }
      }
    }
    softly.assertAll();
  }

  /// Replaces the namespace of every class, property and individual of the ontology with
  /// [#RENAMED]. The names of OWL itself, such as `owl:Thing`, stay.
  private static OWLObjectDuplicator renamer(OWLOntology ontology) {
    Map<IRI, IRI> renaming = new HashMap<>();
    for (OWLEntity entity : ontology.signature().toList()) {
      IRI iri = entity.getIRI();
      if (iri.toString().startsWith(Owl.NAMESPACE)) {
        renaming.put(iri, IRI.create(RENAMED + iri.getFragment()));
      }
    }
    return new OWLObjectDuplicator(ontology.getOWLOntologyManager(), renaming);
  }

  private static OWLOntology create(List<OWLAxiom> axioms) {
    try {
      return OWLManager.createOWLOntologyManager().createOntology(axioms);
    } catch (OWLOntologyCreationException e) {
      throw new IllegalStateException(e);
    }
  }
}
