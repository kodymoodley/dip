package io.github.kodymoodley.dip;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.SimpleConfiguration;

/// An OWL reasoner factory that has passed a basic check, so DIP can use its reasoners for
/// classical checks.
///
/// Every defeasible check is reduced to classical checks, so any reasoner that is sound and
/// complete for the language of those checks can be used (docs/algorithms.md, Section 9). The
/// checks contain the materialisations `¬C ⊔ D`, so that language is at least ALC, even when
/// the ontology itself is in a smaller language such as EL. [#check] asks a reasoner a few
/// questions with known answers and rejects it if it gets one wrong. Passing the check does not
/// prove that a reasoner is complete.
///
/// The only way to get an instance is [#check], so code that holds one knows the check has run.
///
/// Immutable. Safe to share between threads if the wrapped factory is.
final class CheckedReasonerFactory {

  /// Prefix of the names used by the check.
  private static final String CHECK_PREFIX = "urn:io.github.kodymoodley.dip:check#";

  private final OWLReasonerFactory factory;

  private CheckedReasonerFactory(OWLReasonerFactory factory) {
    this.factory = factory;
  }

  /// Checks that reasoners made by `factory` give the right answers to a few basic questions,
  /// and returns the factory marked as checked.
  ///
  /// The questions use negation, disjunction, both role restrictions and an assertion, as the
  /// defeasible checks do. A reasoner that ignores axioms, such as Protégé's "None" or OWLAPI's
  /// structural reasoner, fails them (legacy finding L19).
  ///
  /// @param factory the factory to check
  /// @return the same factory, marked as checked
  /// @throws NullPointerException if `factory` is null
  /// @throws IllegalArgumentException if a reasoner made by `factory` gives a wrong answer or
  ///     fails while answering
  static CheckedReasonerFactory check(OWLReasonerFactory factory) {
    var checked = new CheckedReasonerFactory(Objects.requireNonNull(factory, "factory"));
    checked.askBasicQuestions();
    return checked;
  }

  /// The name the reasoner gives itself, for messages.
  String reasonerName() {
    return factory.getReasonerName();
  }

  /// A new reasoner for a new ontology that holds exactly the given axioms. The caller must
  /// dispose of the reasoner when it is no longer needed.
  ///
  /// The default configuration allows class names that are not in the ontology, which queries
  /// use.
  OWLReasoner createReasoner(Set<OWLAxiom> axioms) {
    OWLOntology ontology;
    try {
      ontology = OWLManager.createOWLOntologyManager().createOntology(axioms);
    } catch (OWLOntologyCreationException e) {
      // Only happens when the ontology name is taken, and a new manager holds no ontologies.
      throw new IllegalStateException("Could not create an ontology in a new manager", e);
    }
    return factory.createReasoner(ontology, new SimpleConfiguration());
  }

  private void askBasicQuestions() {
    OWLDataFactory df = Concepts.factory();
    OWLClass a = df.getOWLClass(IRI.create(CHECK_PREFIX + "A"));
    OWLClass b = df.getOWLClass(IRI.create(CHECK_PREFIX + "B"));
    OWLClass c = df.getOWLClass(IRI.create(CHECK_PREFIX + "C"));
    OWLClass d = df.getOWLClass(IRI.create(CHECK_PREFIX + "D"));
    OWLObjectProperty r = df.getOWLObjectProperty(IRI.create(CHECK_PREFIX + "r"));
    OWLAxiom aHasBSuccessor = df.getOWLSubClassOfAxiom(a, df.getOWLObjectSomeValuesFrom(r, b));
    OWLAxiom bIsC = df.getOWLSubClassOfAxiom(b, c);
    Set<OWLAxiom> tbox = Set.of(aHasBSuccessor, bIsC);
    String given = "given A ⊑ ∃r.B and B ⊑ C";
    OWLClassExpression aWithNoCSuccessor =
        Concepts.and(List.of(a, df.getOWLObjectAllValuesFrom(r, Concepts.not(c))));
    // The materialisation of A ⊑~ D, applied to an A that is not a D.
    OWLClassExpression aNotDWithDefault =
        Concepts.and(List.of(Concepts.or(List.of(Concepts.not(a), d)), a, Concepts.not(d)));
    OWLAxiom xHasNoCSuccessor =
        df.getOWLClassAssertionAxiom(
            aWithNoCSuccessor, df.getOWLNamedIndividual(IRI.create(CHECK_PREFIX + "x")));

    requireRightAnswer(
        answer(tbox, OWLReasoner::isConsistent), "said the axioms are inconsistent, " + given);
    requireRightAnswer(
        answer(tbox, reasoner -> reasoner.isSatisfiable(a)), "said A is unsatisfiable, " + given);
    requireRightAnswer(
        !answer(tbox, reasoner -> reasoner.isSatisfiable(aWithNoCSuccessor)),
        "said A ⊓ ∀r.¬C is satisfiable, " + given);
    requireRightAnswer(
        !answer(tbox, reasoner -> reasoner.isSatisfiable(aNotDWithDefault)),
        "said (¬A ⊔ D) ⊓ A ⊓ ¬D is satisfiable");
    requireRightAnswer(
        !answer(Set.of(aHasBSuccessor, bIsC, xHasNoCSuccessor), OWLReasoner::isConsistent),
        "said (A ⊓ ∀r.¬C)(x) is consistent, " + given);
  }

  /// Asks one question of a new reasoner for the axioms, and disposes of the reasoner.
  private boolean answer(Set<OWLAxiom> axioms, Predicate<OWLReasoner> question) {
    OWLReasoner reasoner;
    try {
      reasoner = createReasoner(axioms);
    } catch (RuntimeException e) {
      throw failedOnCheck(e);
    }
    try {
      return question.test(reasoner);
    } catch (RuntimeException e) {
      throw failedOnCheck(e);
    } finally {
      reasoner.dispose();
    }
  }

  private void requireRightAnswer(boolean right, String wrongAnswer) {
    if (!right) {
      throw new IllegalArgumentException(
          reasonerName()
              + " "
              + wrongAnswer
              + ". DIP needs a reasoner that is sound and complete for the ontology's language and at least ALC.");
    }
  }

  private IllegalArgumentException failedOnCheck(RuntimeException e) {
    return new IllegalArgumentException(
        reasonerName() + " failed on a basic check, so DIP cannot use it: " + e.getMessage(), e);
  }
}
