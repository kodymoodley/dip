package io.github.kodymoodley.dip.reference;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/// Classical entailment checks, each on a fresh ontology and a fresh HermiT reasoner.
///
/// An inconsistent axiom set entails everything. Answers are cached because the naive
/// algorithms ask the same question many times.
final class Classical {

  private record Question(Set<OWLAxiom> axioms, OWLAxiom query) {}

  private final OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
  private final OWLReasonerFactory factory = new ReasonerFactory();
  private final Map<Question, Boolean> answers = new HashMap<>();
  private final Map<Set<OWLAxiom>, Boolean> consistency = new HashMap<>();

  OWLDataFactory dataFactory() {
    return manager.getOWLDataFactory();
  }

  boolean consistent(Set<OWLAxiom> axioms) {
    return consistency.computeIfAbsent(
        Set.copyOf(axioms), a -> withReasoner(a, OWLReasoner::isConsistent));
  }

  /// Whether the axioms entail `query`, a `SubClassOf` axiom or a class assertion.
  ///
  /// HermiT's own `isEntailed` is not used: HermiT 1.4.5.519 answers it wrongly for some class
  /// assertions (docs/algorithms.md, Section 9). So `C ⊑ D` is checked as the unsatisfiability
  /// of `C ⊓ ¬D`, and `C(a)` as the inconsistency of the axioms with `(¬C)(a)`.
  ///
  /// @throws IllegalArgumentException for any other kind of axiom
  boolean entails(Set<OWLAxiom> axioms, OWLAxiom query) {
    if (!consistent(axioms)) {
      return true;
    }
    OWLDataFactory df = dataFactory();
    return switch (query) {
      case OWLSubClassOfAxiom s ->
          unsatisfiable(
              axioms,
              df.getOWLObjectIntersectionOf(
                  s.getSubClass(), df.getOWLObjectComplementOf(s.getSuperClass())));
      case OWLClassAssertionAxiom a -> {
        Set<OWLAxiom> withDenial = new HashSet<>(axioms);
        withDenial.add(
            df.getOWLClassAssertionAxiom(
                df.getOWLObjectComplementOf(a.getClassExpression()), a.getIndividual()));
        yield !consistent(withDenial);
      }
      default -> throw new IllegalArgumentException("Cannot check entailment of " + query);
    };
  }

  /// `axioms |= concept SubClassOf Nothing`.
  boolean unsatisfiable(Set<OWLAxiom> axioms, OWLClassExpression concept) {
    if (!consistent(axioms)) {
      return true;
    }
    OWLAxiom question = dataFactory().getOWLSubClassOfAxiom(concept, dataFactory().getOWLNothing());
    return answers.computeIfAbsent(
        new Question(Set.copyOf(axioms), question),
        q -> withReasoner(q.axioms(), r -> !r.isSatisfiable(concept)));
  }

  private interface Check {
    boolean apply(OWLReasoner reasoner);
  }

  private boolean withReasoner(Set<OWLAxiom> axioms, Check check) {
    OWLOntology ontology;
    try {
      ontology = manager.createOntology(axioms);
    } catch (OWLOntologyCreationException e) {
      throw new IllegalStateException(e);
    }
    OWLReasoner reasoner = factory.createNonBufferingReasoner(ontology);
    try {
      return check.apply(reasoner);
    } finally {
      reasoner.dispose();
      manager.removeOntology(ontology);
    }
  }
}
