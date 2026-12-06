package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDisjointUnionAxiom;
import org.semanticweb.owlapi.model.OWLNaryClassAxiom;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.ReasonerInterruptedException;
import org.semanticweb.owlapi.reasoner.TimeOutException;

/// Classical entailment (⊨ in docs/algorithms.md) for one fixed set of axioms, decided by a
/// reasoner from a [CheckedReasonerFactory].
///
/// The axioms are loaded into one reasoner when the instance is made, and every check uses that
/// reasoner (docs/algorithms.md, Section 8). To check against more axioms, make a new instance
/// with [#with].
///
/// An inconsistent set of axioms entails everything. This class answers that way instead of
/// throwing, and [#isConsistent] tells the two cases apart.
///
/// Each instance holds a reasoner, which may hold memory outside the Java heap, so close it
/// when it is no longer needed. Not thread-safe, because OWL reasoners in general are not.
/// Confine each instance to one thread.
final class EntailmentChecker implements AutoCloseable {

  /// Prefix of the new classes made by [#splitClassAxioms]. Nothing outside this class sees them.
  private static final String SPLIT_PREFIX = "urn:io.github.kodymoodley.dip:split#";

  private final CheckedReasonerFactory factory;
  private final Set<OWLAxiom> axioms;
  private final OWLReasoner reasoner;
  private final boolean consistent;

  /// Whether the reasoner holds the split form of the axioms (see [#splitClassAxioms]).
  private final boolean split;

  /// A loaded reasoner, whether it holds the split form of the axioms, and whether they are
  /// consistent.
  private record Loaded(OWLReasoner reasoner, boolean split, boolean consistent) {}

  private EntailmentChecker(
      CheckedReasonerFactory factory, Set<OWLAxiom> axioms, boolean splitFirst) {
    this.factory = factory;
    this.axioms = axioms;
    Loaded loaded = loadAxioms(splitFirst);
    this.reasoner = loaded.reasoner();
    this.split = loaded.split();
    this.consistent = loaded.consistent();
  }

  /// A checker for the given axioms, with a reasoner made by `factory`.
  ///
  /// @throws NullPointerException if an argument or an axiom is null
  /// @throws ReasonerFailureException if the reasoner cannot load the axioms or check whether
  ///     they are consistent
  static EntailmentChecker of(
      CheckedReasonerFactory factory, Collection<? extends OWLAxiom> axioms) {
    return new EntailmentChecker(
        Objects.requireNonNull(factory, "factory"), orderedCopy(axioms), false);
  }

  /// A checker for these axioms together with `more`, with a reasoner from the same factory.
  /// This instance is not changed and stays open.
  ///
  /// @throws NullPointerException if an axiom is null
  /// @throws ReasonerFailureException if the reasoner cannot load the axioms or check whether
  ///     they are consistent
  EntailmentChecker with(Collection<? extends OWLAxiom> more) {
    Set<OWLAxiom> union = new LinkedHashSet<>(axioms);
    union.addAll(more);
    // If the reasoner needed the split form for these axioms, it will need it for more axioms too.
    return new EntailmentChecker(factory, orderedCopy(union), split);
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
    return consistent
        && callReasoner(
            "checking whether " + concept + " is satisfiable",
            () -> reasoner.isSatisfiable(concept));
  }

  /// Whether the axioms entail `sub ⊑ sup`. Always true when the axioms are inconsistent.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entails(OWLClassExpression sub, OWLClassExpression sup) {
    return !isSatisfiable(Concepts.and(List.of(sub, Concepts.not(sup))));
  }

  /// Disposes of the reasoner. The checker must not be used afterwards.
  @Override
  public void close() {
    reasoner.dispose();
  }

  /// A reasoner for the axioms, with the answer to whether they are consistent. That first check
  /// happens here because many reasoners, HermiT among them, report loading errors only then,
  /// and [#loadAxioms] must see those errors to retry. On failure the reasoner is disposed of.
  private Loaded load(Set<OWLAxiom> toLoad, boolean split) {
    OWLReasoner loaded = factory.createReasoner(toLoad);
    try {
      return new Loaded(loaded, split, loaded.isConsistent());
    } catch (RuntimeException e) {
      loaded.dispose();
      throw e;
    }
  }

  /// Loads the axioms as they are, or in the split form if `splitFirst` is true or the reasoner
  /// fails on them as they are.
  private Loaded loadAxioms(boolean splitFirst) {
    if (splitFirst) {
      try {
        return load(splitClassAxioms(axioms), true);
      } catch (RuntimeException e) {
        throw failure("loading the axioms", e);
      }
    }
    try {
      return load(axioms, false);
    } catch (TimeOutException | ReasonerInterruptedException stopped) {
      throw failure("loading the axioms", stopped);
    } catch (RuntimeException asGiven) {
      // HermiT 1.4.5.519 throws a NullPointerException on any class axiom that its simplifier
      // turns into "Thing SubClassOf Nothing", such as SubClassOf(owl:Thing
      // ObjectSomeValuesFrom(r owl:Nothing)). The split form has the same consequences and
      // avoids this (docs/algorithms.md, Section 9). The retry also helps any other reasoner
      // that fails on the original axioms but not on the split ones.
      try {
        return load(splitClassAxioms(axioms), true);
      } catch (RuntimeException e) {
        e.addSuppressed(asGiven);
        throw failure("loading the axioms", e);
      }
    }
  }

  private boolean callReasoner(String task, BooleanSupplier call) {
    try {
      return call.getAsBoolean();
    } catch (RuntimeException e) {
      throw failure(task, e);
    }
  }

  private ReasonerFailureException failure(String task, RuntimeException cause) {
    return new ReasonerFailureException(
        factory.reasonerName() + " failed while " + task + ": " + cause.getMessage(), cause);
  }

  /// A copy that keeps the order of the axioms, so that every run gives the reasoner the axioms
  /// in the same order.
  private static Set<OWLAxiom> orderedCopy(Collection<? extends OWLAxiom> axioms) {
    LinkedHashSet<OWLAxiom> copy = new LinkedHashSet<>();
    for (OWLAxiom axiom : axioms) {
      copy.add(Objects.requireNonNull(axiom, "axiom"));
    }
    return Collections.unmodifiableSequencedSet(copy);
  }

  /// The same axioms with every class axiom written as `SubClassOf` axioms, and each
  /// `SubClassOf(C D)` replaced by `SubClassOf(C X)` and `SubClassOf(X D)` for a new class X.
  /// Given any model of the original axioms, setting X to C gives a model of the new ones, and
  /// the new ones entail `C ⊑ D`. So both sets have the same consequences in the original
  /// vocabulary. HermiT never simplifies either half to `Thing SubClassOf Nothing`, because each
  /// contains the class name X.
  static Set<OWLAxiom> splitClassAxioms(Set<OWLAxiom> axioms) {
    Set<OWLAxiom> result = new LinkedHashSet<>();
    int count = 0;
    for (OWLAxiom axiom : axioms) {
      List<OWLSubClassOfAxiom> subClassAxioms = asSubClassAxioms(axiom);
      if (subClassAxioms.isEmpty()) {
        result.add(axiom);
      }
      for (OWLSubClassOfAxiom s : subClassAxioms) {
        OWLClass middle = Concepts.factory().getOWLClass(IRI.create(SPLIT_PREFIX + count++));
        result.add(Concepts.factory().getOWLSubClassOfAxiom(s.getSubClass(), middle));
        result.add(Concepts.factory().getOWLSubClassOfAxiom(middle, s.getSuperClass()));
      }
    }
    return result;
  }

  /// The axiom as `SubClassOf` axioms, or an empty list if it is not a class axiom.
  private static List<OWLSubClassOfAxiom> asSubClassAxioms(OWLAxiom axiom) {
    return switch (axiom) {
      case OWLSubClassOfAxiom s -> List.of(s);
      case OWLNaryClassAxiom n -> List.copyOf(n.asOWLSubClassOfAxioms());
      case OWLDisjointUnionAxiom u -> {
        List<OWLSubClassOfAxiom> parts =
            new ArrayList<>(u.getOWLEquivalentClassesAxiom().asOWLSubClassOfAxioms());
        parts.addAll(u.getOWLDisjointClassesAxiom().asOWLSubClassOfAxioms());
        yield parts;
      }
      default -> List.of();
    };
  }
}
