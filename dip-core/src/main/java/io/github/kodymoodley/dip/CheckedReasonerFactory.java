package io.github.kodymoodley.dip;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.semanticweb.HermiT.Configuration;
import org.semanticweb.HermiT.ReasonerFactory;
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
import org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration;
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
  private final boolean supportsNominals;

  private CheckedReasonerFactory(OWLReasonerFactory factory, boolean supportsNominals) {
    this.factory = factory;
    this.supportsNominals = supportsNominals;
  }

  /// Checks that reasoners made by `factory` give the right answers to a few basic questions,
  /// and returns the factory marked as checked.
  ///
  /// The questions use negation, disjunction, both role restrictions and an assertion, as the
  /// defeasible checks do. A reasoner that ignores axioms, such as Protégé's "None" or OWLAPI's
  /// structural reasoner, fails them (docs/audit.md, finding L19).
  ///
  /// @param factory the factory to check
  /// @return the same factory, marked as checked
  /// @throws NullPointerException if `factory` is null
  /// @throws IllegalArgumentException if a reasoner made by `factory` gives a wrong answer or
  ///     fails while answering
  /// @throws ReasoningInterruptedException if the thread is interrupted
  static CheckedReasonerFactory check(OWLReasonerFactory factory) {
    var checked = new CheckedReasonerFactory(Objects.requireNonNull(factory, "factory"), false);
    checked.askBasicQuestions();
    return new CheckedReasonerFactory(factory, checked.answersNominalQuestions());
  }

  /// Whether the reasoner answered two questions about a nominal `{x}` correctly. Such a reasoner
  /// can answer a check about one individual on a reasoner already loaded with the assertions
  /// (docs/algorithms.md, Section 8); others still work, but load a reasoner for each check.
  boolean supportsNominals() {
    return supportsNominals;
  }

  /// HermiT, checked the first time it is needed and then shared. HermiT's factory keeps no
  /// state, so one checked instance serves every caller.
  ///
  /// Only a check that succeeds is remembered: a check interrupted or failed is tried again on
  /// the next call. A static holder class would remember the failure for good. Two threads may
  /// both check at the same time, which costs a little time and does no harm.
  ///
  /// @throws ReasoningInterruptedException if the thread is interrupted during the check
  static CheckedReasonerFactory hermit() {
    CheckedReasonerFactory known = HERMIT.get();
    if (known != null) {
      return known;
    }
    CheckedReasonerFactory checked = check(new ReasonerFactory());
    HERMIT.compareAndSet(null, checked);
    return checked;
  }

  /// The checked HermiT factory, once a check has succeeded.
  private static final AtomicReference<@Nullable CheckedReasonerFactory> HERMIT =
      new AtomicReference<>();

  /// The name the reasoner gives itself, for messages.
  String reasonerName() {
    return factory.getReasonerName();
  }

  /// A new reasoner for a new ontology that holds exactly the given axioms. The caller must
  /// dispose of the reasoner when it is no longer needed.
  ///
  /// Both configurations used allow class names that are not in the ontology, which queries
  /// use. HermiT gets its own configuration: given an OWLAPI configuration, it starts a timer
  /// thread and then clears the interrupt status of an interrupted thread whenever it is called,
  /// which would make a question impossible to cancel. Its own configuration has no timer.
  OWLReasoner createReasoner(Set<OWLAxiom> axioms) {
    OWLOntology ontology;
    try {
      ontology = OWLManager.createOWLOntologyManager().createOntology(axioms);
    } catch (OWLOntologyCreationException e) {
      // Only happens when the ontology name is taken, and a new manager holds no ontologies.
      throw new IllegalStateException("Could not create an ontology in a new manager", e);
    }
    OWLReasonerConfiguration configuration =
        factory instanceof ReasonerFactory ? new Configuration() : new SimpleConfiguration();
    return factory.createReasoner(ontology, configuration);
  }

  private void askBasicQuestions() {
    OWLDataFactory df = Concepts.factory();
    OWLClass a = df.getOWLClass(IRI.create(CHECK_PREFIX + "A"));
    OWLClass b = df.getOWLClass(IRI.create(CHECK_PREFIX + "B"));
    OWLClass c = df.getOWLClass(IRI.create(CHECK_PREFIX + "C"));
    OWLClass d = df.getOWLClass(IRI.create(CHECK_PREFIX + "D"));
    OWLObjectProperty role = df.getOWLObjectProperty(IRI.create(CHECK_PREFIX + "r"));
    OWLAxiom aHasBSuccessor = df.getOWLSubClassOfAxiom(a, df.getOWLObjectSomeValuesFrom(role, b));
    OWLAxiom bIsC = df.getOWLSubClassOfAxiom(b, c);
    Set<OWLAxiom> tbox = Set.of(aHasBSuccessor, bIsC);
    String given = "given A ⊑ ∃r.B and B ⊑ C";
    OWLClassExpression aWithNoCSuccessor =
        Concepts.and(List.of(a, df.getOWLObjectAllValuesFrom(role, Concepts.not(c))));
    // The materialisation of A ⊑~ D, applied to an A that is not a D.
    OWLClassExpression aNotDWithDefault =
        Concepts.and(List.of(Concepts.or(List.of(Concepts.not(a), d)), a, Concepts.not(d)));
    OWLAxiom xHasNoCSuccessor =
        df.getOWLClassAssertionAxiom(
            aWithNoCSuccessor, df.getOWLNamedIndividual(IRI.create(CHECK_PREFIX + "x")));

    withReasoner(
        tbox,
        reasoner -> {
          requireRightAnswer(
              answer(reasoner, OWLReasoner::isConsistent),
              "said the axioms are inconsistent, " + given);
          requireRightAnswer(
              answer(reasoner, r -> r.isSatisfiable(a)), "said A is unsatisfiable, " + given);
          requireRightAnswer(
              !answer(reasoner, r -> r.isSatisfiable(aWithNoCSuccessor)),
              "said A ⊓ ∀r.¬C is satisfiable, " + given);
          requireRightAnswer(
              !answer(reasoner, r -> r.isSatisfiable(aNotDWithDefault)),
              "said (¬A ⊔ D) ⊓ A ⊓ ¬D is satisfiable");
        });
    withReasoner(
        Set.of(aHasBSuccessor, bIsC, xHasNoCSuccessor),
        reasoner ->
            requireRightAnswer(
                !answer(reasoner, OWLReasoner::isConsistent),
                "said (A ⊓ ∀r.¬C)(x) is consistent, " + given));
  }

  /// Asks, given `A(x)`, whether `{x} ⊓ ¬A` is satisfiable, which it is not, and whether
  /// `{x} ⊓ B` is, which it is. A reasoner that gets either wrong, or fails on them, is still
  /// used, without nominals. Failing here is an answer, not an error, so every runtime failure of
  /// the reasoner counts as "no".
  private boolean answersNominalQuestions() {
    OWLDataFactory df = Concepts.factory();
    OWLClass a = df.getOWLClass(IRI.create(CHECK_PREFIX + "A"));
    OWLClass b = df.getOWLClass(IRI.create(CHECK_PREFIX + "B"));
    var x = df.getOWLNamedIndividual(IRI.create(CHECK_PREFIX + "x"));
    OWLClassExpression justX = df.getOWLObjectOneOf(x);
    OWLReasoner reasoner = null;
    try {
      EntailmentChecker.requireNotInterrupted();
      reasoner = createReasoner(Set.of(df.getOWLClassAssertionAxiom(a, x)));
      OWLReasoner loaded = reasoner;
      return answer(loaded, r -> !r.isSatisfiable(Concepts.and(List.of(justX, Concepts.not(a)))))
          && answer(loaded, r -> r.isSatisfiable(Concepts.and(List.of(justX, b))));
    } catch (ReasoningInterruptedException interrupted) {
      throw interrupted;
    } catch (RuntimeException _) {
      return false;
    } finally {
      if (reasoner != null) {
        EntailmentChecker.dispose(reasoner);
      }
    }
  }

  /// Makes a reasoner for the axioms, asks it the questions, and disposes of it.
  private void withReasoner(Set<OWLAxiom> axioms, Consumer<OWLReasoner> questions) {
    EntailmentChecker.requireNotInterrupted();
    OWLReasoner reasoner;
    try {
      reasoner = createReasoner(axioms);
    } catch (RuntimeException e) {
      throw failedOnCheck(e);
    }
    try {
      questions.accept(reasoner);
    } finally {
      EntailmentChecker.dispose(reasoner);
    }
  }

  /// The reasoner's answer to one question, with any failure reported as a failed check.
  private boolean answer(OWLReasoner reasoner, Predicate<OWLReasoner> question) {
    EntailmentChecker.requireNotInterrupted();
    try {
      return question.test(reasoner);
    } catch (RuntimeException e) {
      throw failedOnCheck(e);
    }
  }

  private void requireRightAnswer(boolean right, String wrongAnswer) {
    if (!right) {
      throw new IllegalArgumentException(
          reasonerName()
              + " "
              + wrongAnswer
              + ". DIP needs a reasoner that is sound and complete for the ontology's language "
              + "and at least ALC.");
    }
  }

  private IllegalArgumentException failedOnCheck(RuntimeException e) {
    return new IllegalArgumentException(
        reasonerName()
            + " failed on a basic check, so DIP cannot use it: "
            + EntailmentChecker.describe(e),
        e);
  }
}
