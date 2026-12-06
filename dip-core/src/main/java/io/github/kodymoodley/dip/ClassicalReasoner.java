package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLDisjointClassesAxiom;
import org.semanticweb.owlapi.model.OWLDisjointUnionAxiom;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;
import org.semanticweb.owlapi.reasoner.SimpleConfiguration;

/// Classical entailment (⊨ in docs/algorithms.md) for one fixed set of axioms, decided by an
/// OWL reasoner that the caller chooses.
///
/// Every defeasible check is reduced to classical checks, so any reasoner that is sound and
/// complete for the language of the checks will do (docs/algorithms.md, Section 9). The checks
/// contain the materialisations `¬C ⊔ D`, so that language is at least ALC, even when the
/// ontology itself is in a smaller language such as EL. [#of] runs a few basic checks first and
/// rejects a reasoner that gets one wrong.
///
/// The axioms are loaded into one reasoner when the instance is made, and every check uses that
/// reasoner (docs/algorithms.md, Section 8). To check against more axioms, make a new instance
/// with [#with].
///
/// An inconsistent set of axioms entails everything. This class answers that way instead of
/// throwing, and [#isConsistent] tells the two cases apart.
///
/// Not thread-safe, because OWL reasoners in general are not. Confine each instance to one thread.
final class ClassicalReasoner {

  /// Prefix of the fresh classes used by [#splitClassAxioms]. Nothing outside this class sees them.
  private static final String SPLIT_PREFIX = "urn:io.github.kodymoodley.dip:split#";

  /// Prefix of the names used by [#checkBasicAnswers].
  private static final String CHECK_PREFIX = "urn:io.github.kodymoodley.dip:check#";

  private final OWLReasonerFactory factory;
  private final Set<OWLAxiom> axioms;
  private final OWLReasoner reasoner;
  private final boolean consistent;

  private ClassicalReasoner(OWLReasonerFactory factory, Set<OWLAxiom> axioms) {
    this.factory = factory;
    this.axioms = axioms;
    OWLReasoner loaded;
    try {
      loaded = load(factory, axioms);
    } catch (RuntimeException asGiven) {
      // HermiT 1.4.5.519 throws a NullPointerException on any class axiom that its simplifier
      // turns into "Thing SubClassOf Nothing", such as SubClassOf(owl:Thing ObjectSomeValuesFrom(r
      // owl:Nothing)). The split form has the same consequences and avoids this
      // (docs/algorithms.md, Section 9). Retrying also covers any failure of another reasoner
      // that the split form avoids.
      try {
        loaded = load(factory, splitClassAxioms(axioms));
      } catch (RuntimeException split) {
        split.addSuppressed(asGiven);
        throw new ReasonerFailureException(
            factory.getReasonerName() + " could not load the axioms: " + split.getMessage(), split);
      }
    }
    this.reasoner = loaded;
    this.consistent = ask("checking consistency", reasoner::isConsistent);
  }

  /// A reasoner for the given axioms, made by `factory`.
  ///
  /// @throws IllegalArgumentException if the reasoner gets a basic check wrong or cannot answer
  ///     it, which shows it is not sound and complete for ALC
  /// @throws ReasonerFailureException if the reasoner cannot load the axioms
  static ClassicalReasoner of(OWLReasonerFactory factory, Collection<? extends OWLAxiom> axioms) {
    Objects.requireNonNull(factory, "factory");
    checkBasicAnswers(factory);
    return new ClassicalReasoner(factory, Set.copyOf(axioms));
  }

  /// A reasoner of the same kind for these axioms together with `more`. This instance is not
  /// changed.
  ///
  /// @throws ReasonerFailureException if the reasoner cannot load the axioms
  ClassicalReasoner with(Collection<? extends OWLAxiom> more) {
    Set<OWLAxiom> union = new LinkedHashSet<>(axioms);
    union.addAll(more);
    return new ClassicalReasoner(factory, Set.copyOf(union));
  }

  /// The axioms this reasoner checks against.
  Set<OWLAxiom> axioms() {
    return axioms;
  }

  /// Whether the axioms have a model.
  boolean isConsistent() {
    return consistent;
  }

  /// Whether some model of the axioms gives the concept an element. Always false when the axioms
  /// are inconsistent.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean isSatisfiable(OWLClassExpression concept) {
    Objects.requireNonNull(concept, "concept");
    return consistent && ask("checking whether " + concept + " is satisfiable", () -> reasoner.isSatisfiable(concept));
  }

  /// Whether the axioms entail `sub ⊑ sup`. Always true when the axioms are inconsistent.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entails(OWLClassExpression sub, OWLClassExpression sup) {
    return !isSatisfiable(Concepts.and(List.of(sub, Concepts.not(sup))));
  }

  private static OWLReasoner load(OWLReasonerFactory factory, Set<OWLAxiom> axioms) {
    OWLOntology ontology;
    try {
      ontology = OWLManager.createOWLOntologyManager().createOntology(axioms);
    } catch (OWLOntologyCreationException e) {
      // Only happens when the ontology name is taken, and a new manager holds no ontologies.
      throw new IllegalStateException("Could not create an ontology in a new manager", e);
    }
    // The default configuration allows names that are not in the ontology, which queries use.
    OWLReasoner reasoner = factory.createReasoner(ontology, new SimpleConfiguration());
    // Many reasoners, HermiT among them, do most of their loading work on the first check.
    reasoner.isConsistent();
    return reasoner;
  }

  private boolean ask(String what, BooleanSupplier check) {
    try {
      return check.getAsBoolean();
    } catch (RuntimeException e) {
      throw new ReasonerFailureException(
          factory.getReasonerName() + " failed while " + what + ": " + e.getMessage(), e);
    }
  }

  /// Asks a reasoner made by `factory` questions whose answers every sound and complete reasoner
  /// for ALC gets right. They use negation, disjunction, both role restrictions and an
  /// assertion, as the defeasible checks do. A reasoner that ignores axioms, such as Protégé's
  /// "None" or OWLAPI's structural reasoner, fails them (legacy finding L19). Passing them does
  /// not prove that a reasoner is complete.
  private static void checkBasicAnswers(OWLReasonerFactory factory) {
    OWLDataFactory df = Concepts.factory();
    OWLClass a = df.getOWLClass(IRI.create(CHECK_PREFIX + "A"));
    OWLClass b = df.getOWLClass(IRI.create(CHECK_PREFIX + "B"));
    OWLClass c = df.getOWLClass(IRI.create(CHECK_PREFIX + "C"));
    OWLClass d = df.getOWLClass(IRI.create(CHECK_PREFIX + "D"));
    OWLObjectProperty r = df.getOWLObjectProperty(IRI.create(CHECK_PREFIX + "r"));
    OWLClassExpression aWithNoCSuccessor = Concepts.and(List.of(a, df.getOWLObjectAllValuesFrom(r, Concepts.not(c))));
    // The materialisation of A ⊑~ D applied to an A that is not D.
    OWLClassExpression defaultBroken = Concepts.and(List.of(Concepts.or(List.of(Concepts.not(a), d)), a, Concepts.not(d)));
    String given = "given A ⊑ ∃r.B and B ⊑ C";
    try {
      var tbox = new ClassicalReasoner(factory, Set.of(
          df.getOWLSubClassOfAxiom(a, df.getOWLObjectSomeValuesFrom(r, b)), df.getOWLSubClassOfAxiom(b, c)));
      require(factory, tbox.isConsistent(), "said the axioms are inconsistent, " + given);
      require(factory, tbox.isSatisfiable(a), "said A is unsatisfiable, " + given);
      require(factory, !tbox.isSatisfiable(aWithNoCSuccessor), "said A ⊓ ∀r.¬C is satisfiable, " + given);
      require(factory, !tbox.isSatisfiable(defaultBroken), "said (¬A ⊔ D) ⊓ A ⊓ ¬D is satisfiable");
      var withAssertion = tbox.with(Set.of(
          df.getOWLClassAssertionAxiom(aWithNoCSuccessor, df.getOWLNamedIndividual(IRI.create(CHECK_PREFIX + "x")))));
      require(factory, !withAssertion.isConsistent(), "said (A ⊓ ∀r.¬C)(x) is consistent, " + given);
    } catch (ReasonerFailureException e) {
      throw new IllegalArgumentException(
          factory.getReasonerName() + " could not answer a basic check, so DIP cannot use it: " + e.getMessage(), e);
    }
  }

  private static void require(OWLReasonerFactory factory, boolean correct, String wrongAnswer) {
    if (!correct) {
      throw new IllegalArgumentException(factory.getReasonerName() + " " + wrongAnswer
          + ". DIP needs a reasoner that is sound and complete for the ontology's language and at least ALC.");
    }
  }

  /// The same axioms with every class axiom written as `SubClassOf` axioms, and each
  /// `SubClassOf(C D)` replaced by `SubClassOf(C X)` and `SubClassOf(X D)` for a fresh class X.
  /// Given any model of the original axioms, setting X to C gives a model of the new ones, and
  /// the new ones entail `C ⊑ D`. So both sets have the same consequences in the original
  /// vocabulary. HermiT never simplifies either half to `Thing SubClassOf Nothing`, because each
  /// contains the class name X.
  static Set<OWLAxiom> splitClassAxioms(Set<OWLAxiom> axioms) {
    Set<OWLAxiom> result = new LinkedHashSet<>();
    int fresh = 0;
    for (OWLAxiom axiom : axioms) {
      List<OWLSubClassOfAxiom> subClassAxioms = asSubClassAxioms(axiom);
      if (subClassAxioms.isEmpty()) {
        result.add(axiom);
      }
      for (OWLSubClassOfAxiom s : subClassAxioms) {
        OWLClass link = Concepts.factory().getOWLClass(IRI.create(SPLIT_PREFIX + fresh++));
        result.add(Concepts.factory().getOWLSubClassOfAxiom(s.getSubClass(), link));
        result.add(Concepts.factory().getOWLSubClassOfAxiom(link, s.getSuperClass()));
      }
    }
    return result;
  }

  /// The axiom as `SubClassOf` axioms, or an empty list if it is not a class axiom.
  private static List<OWLSubClassOfAxiom> asSubClassAxioms(OWLAxiom axiom) {
    return switch (axiom) {
      case OWLSubClassOfAxiom s -> List.of(s);
      case OWLEquivalentClassesAxiom e -> List.copyOf(e.asOWLSubClassOfAxioms());
      case OWLDisjointClassesAxiom d -> List.copyOf(d.asOWLSubClassOfAxioms());
      case OWLDisjointUnionAxiom u -> {
        List<OWLSubClassOfAxiom> parts = new ArrayList<>(u.getOWLEquivalentClassesAxiom().asOWLSubClassOfAxioms());
        parts.addAll(u.getOWLDisjointClassesAxiom().asOWLSubClassOfAxioms());
        yield parts;
      }
      default -> List.of();
    };
  }
}
