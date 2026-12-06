package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDisjointClassesAxiom;
import org.semanticweb.owlapi.model.OWLDisjointUnionAxiom;
import org.semanticweb.owlapi.model.OWLEquivalentClassesAxiom;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.reasoner.OWLReasoner;

/// Classical entailment (⊨ in docs/algorithms.md) for one fixed set of axioms, decided by HermiT.
///
/// The axioms are loaded into one HermiT reasoner when the instance is made, and every check
/// uses that reasoner (docs/algorithms.md, Section 8). To check against more axioms, make a new
/// instance with [#with].
///
/// An inconsistent set of axioms entails everything. This class answers that way instead of
/// throwing, and [#isConsistent] tells the two cases apart.
///
/// Not thread-safe, because HermiT reasoners are not. Confine each instance to one thread.
final class ClassicalReasoner {

  /// Prefix of the fresh classes used by [#splitClassAxioms]. Nothing outside this class sees them.
  private static final String SPLIT_PREFIX = "urn:io.github.kodymoodley.dip:split#";

  private final Set<OWLAxiom> axioms;
  private final OWLReasoner reasoner;
  private final boolean consistent;

  private ClassicalReasoner(Set<OWLAxiom> axioms) {
    this.axioms = axioms;
    OWLReasoner loaded;
    try {
      loaded = load(axioms);
    } catch (RuntimeException asGiven) {
      // HermiT 1.4.5.519 throws a NullPointerException on any class axiom that its simplifier
      // turns into "Thing SubClassOf Nothing", such as SubClassOf(owl:Thing ObjectSomeValuesFrom(r
      // owl:Nothing)). The split form has the same consequences and avoids this
      // (docs/algorithms.md, Section 9). Retrying covers any other failure the split form avoids.
      try {
        loaded = load(splitClassAxioms(axioms));
      } catch (RuntimeException split) {
        split.addSuppressed(asGiven);
        throw new ReasonerFailureException("HermiT could not load the axioms: " + split.getMessage(), split);
      }
    }
    this.reasoner = loaded;
    this.consistent = ask("checking consistency", reasoner::isConsistent);
  }

  /// A reasoner for the given axioms.
  ///
  /// @throws ReasonerFailureException if HermiT cannot load the axioms
  static ClassicalReasoner of(Collection<? extends OWLAxiom> axioms) {
    return new ClassicalReasoner(Set.copyOf(axioms));
  }

  /// A reasoner for these axioms together with `more`. This instance is not changed.
  ///
  /// @throws ReasonerFailureException if HermiT cannot load the axioms
  ClassicalReasoner with(Collection<? extends OWLAxiom> more) {
    Set<OWLAxiom> union = new LinkedHashSet<>(axioms);
    union.addAll(more);
    return new ClassicalReasoner(Set.copyOf(union));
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
  /// @throws ReasonerFailureException if HermiT fails
  boolean isSatisfiable(OWLClassExpression concept) {
    Objects.requireNonNull(concept, "concept");
    return consistent && ask("checking whether " + concept + " is satisfiable", () -> reasoner.isSatisfiable(concept));
  }

  /// Whether the axioms entail `sub ⊑ sup`. Always true when the axioms are inconsistent.
  ///
  /// @throws ReasonerFailureException if HermiT fails
  boolean entails(OWLClassExpression sub, OWLClassExpression sup) {
    return !isSatisfiable(Concepts.and(List.of(sub, Concepts.not(sup))));
  }

  private static OWLReasoner load(Set<OWLAxiom> axioms) {
    OWLOntology ontology;
    try {
      ontology = OWLManager.createOWLOntologyManager().createOntology(axioms);
    } catch (OWLOntologyCreationException e) {
      // Only happens when the ontology name is taken, and a new manager holds no ontologies.
      throw new IllegalStateException("Could not create an ontology in a new manager", e);
    }
    OWLReasoner reasoner = new ReasonerFactory().createReasoner(ontology);
    // HermiT does most of its loading work lazily, on the first check.
    reasoner.isConsistent();
    return reasoner;
  }

  private static boolean ask(String what, BooleanSupplier check) {
    try {
      return check.getAsBoolean();
    } catch (RuntimeException e) {
      throw new ReasonerFailureException("HermiT failed while " + what + ": " + e.getMessage(), e);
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
