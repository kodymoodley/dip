package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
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
        Objects.requireNonNull(factory, "factory"), Ordered.copyOf(axioms), false);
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
    return new EntailmentChecker(factory, Ordered.copyOf(union), split);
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
    // Simplified first: HermiT crashes on some concepts that are ⊥ in disguise, such as
    // `owl:Nothing or not owl:Thing` (see Concepts#simplified).
    OWLClassExpression simple = Concepts.simplified(concept);
    if (!consistent || simple.isOWLNothing()) {
      return false;
    }
    return simple.isOWLThing()
        || callReasoner(
            () -> "checking whether " + concept + " is satisfiable",
            () -> reasoner.isSatisfiable(simple));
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
    dispose(reasoner);
  }

  /// Disposes of the reasoner and keeps the thread's interrupt status. A reasoner may clear the
  /// status of an interrupted thread, as HermiT 1.4.5.519 does when it runs with an OWLAPI
  /// configuration (see [CheckedReasonerFactory#createReasoner]). Without this, a question
  /// that was cancelled while a reasoner was being replaced would run on to the end.
  static void dispose(OWLReasoner reasoner) {
    boolean interrupted = Thread.interrupted();
    try {
      reasoner.dispose();
    } finally {
      if (interrupted) {
        Thread.currentThread().interrupt();
      }
    }
  }

  /// A reasoner for the axioms, with the answer to whether they are consistent. That first check
  /// happens here because many reasoners, HermiT among them, report loading errors only then,
  /// and [#loadAxioms] must see those errors to retry. On failure the reasoner is disposed of.
  ///
  /// @throws ReasoningInterruptedException if the thread or the reasoner was interrupted
  private Loaded load(Set<OWLAxiom> toLoad, boolean split) {
    requireNotInterrupted();
    try {
      OWLReasoner loaded = factory.createReasoner(toLoad);
      // A finally block, unlike a catch, also disposes of the reasoner after an error such as
      // StackOverflowError.
      boolean answered = false;
      try {
        // Making the reasoner can take long, and an interrupted reasoner may clear the interrupt
        // status when it is asked anything more.
        requireNotInterrupted();
        var result = new Loaded(loaded, split, loaded.isConsistent());
        answered = true;
        return result;
      } finally {
        if (!answered) {
          dispose(loaded);
        }
      }
    } catch (ReasonerInterruptedException interrupted) {
      throw new ReasoningInterruptedException("The reasoner was interrupted", interrupted);
    }
  }

  /// Loads the axioms as they are, or in the split form if `splitFirst` is true or the reasoner
  /// fails on them as they are. An interrupt is never reported as a failure of the reasoner.
  private Loaded loadAxioms(boolean splitFirst) {
    if (splitFirst) {
      try {
        return load(splitClassAxioms(axioms), true);
      } catch (ReasoningInterruptedException interrupted) {
        throw interrupted;
      } catch (RuntimeException e) {
        throw failure("loading the axioms", e);
      }
    }
    try {
      return load(axioms, false);
    } catch (ReasoningInterruptedException interrupted) {
      throw interrupted;
    } catch (TimeOutException stopped) {
      throw failure("loading the axioms", stopped);
    } catch (RuntimeException asGiven) {
      // HermiT 1.4.5.519 crashes on any class axiom that its simplifier turns into "Thing
      // SubClassOf Nothing", such as SubClassOf(owl:Thing ObjectSomeValuesFrom(r owl:Nothing)),
      // and on a class assertion whose class it simplifies to an empty union. The split form
      // has the same consequences and avoids this (docs/algorithms.md, Section 9). The retry
      // also helps any other reasoner that fails on the original axioms but not on the split
      // ones. If the retry fails too, the first failure explains the problem best.
      try {
        return load(splitClassAxioms(axioms), true);
      } catch (ReasoningInterruptedException interrupted) {
        throw interrupted;
      } catch (RuntimeException e) {
        asGiven.addSuppressed(e);
        throw failure("loading the axioms", asGiven);
      }
    }
  }

  /// The reasoner's answer. `task` says what it was asked, for the message if it fails; it is
  /// only worked out then, because writing out a large concept takes time.
  private boolean callReasoner(Supplier<String> task, BooleanSupplier call) {
    requireNotInterrupted();
    try {
      return call.getAsBoolean();
    } catch (ReasonerInterruptedException interrupted) {
      throw new ReasoningInterruptedException("The reasoner was interrupted", interrupted);
    } catch (RuntimeException e) {
      throw failure(task.get(), e);
    }
  }

  /// Stops when the thread has been interrupted, leaving its interrupt status set, so that a
  /// long question can be cancelled between classical checks. Called before every call to a
  /// reasoner, so that no reasoner is asked anything on an interrupted thread, which some
  /// reasoners answer by clearing the interrupt status.
  static void requireNotInterrupted() {
    if (Thread.currentThread().isInterrupted()) {
      throw new ReasoningInterruptedException("The thread asking the question was interrupted");
    }
  }

  private ReasonerFailureException failure(String task, RuntimeException cause) {
    return new ReasonerFailureException(
        factory.reasonerName() + " failed while " + task + ": " + describe(cause), cause);
  }

  /// The message of the exception, or its kind when it has no message, as HermiT's
  /// NullPointerExceptions often do.
  static String describe(RuntimeException e) {
    return Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName());
  }

  /// The same axioms with every class axiom written as `SubClassOf` axioms, each
  /// `SubClassOf(C D)` replaced by `SubClassOf(C X)` and `SubClassOf(X D)` for a new class X,
  /// and the class expressions of class axioms and class assertions simplified (see
  /// [Concepts#simplified]). Given any model of the original axioms, setting X to C gives a
  /// model of the new ones, and the new ones entail `C ⊑ D`. So both sets have the same
  /// consequences in the original vocabulary. HermiT never simplifies a split axiom to `Thing
  /// SubClassOf Nothing`, because each half contains the class name X, and no simplified class
  /// expression holds a union of concepts that are all ⊥.
  static Set<OWLAxiom> splitClassAxioms(Set<OWLAxiom> axioms) {
    Set<OWLAxiom> result = new LinkedHashSet<>();
    int count = 0;
    for (OWLAxiom axiom : axioms) {
      if (axiom instanceof OWLClassAssertionAxiom assertion) {
        result.add(
            Concepts.factory()
                .getOWLClassAssertionAxiom(
                    Concepts.simplified(assertion.getClassExpression()),
                    assertion.getIndividual()));
        continue;
      }
      List<OWLSubClassOfAxiom> subClassAxioms = asSubClassAxioms(axiom);
      if (subClassAxioms.isEmpty()) {
        result.add(axiom);
      }
      for (OWLSubClassOfAxiom s : subClassAxioms) {
        OWLClass middle = Concepts.factory().getOWLClass(IRI.create(SPLIT_PREFIX + count++));
        result.add(
            Concepts.factory().getOWLSubClassOfAxiom(Concepts.simplified(s.getSubClass()), middle));
        result.add(
            Concepts.factory()
                .getOWLSubClassOfAxiom(middle, Concepts.simplified(s.getSuperClass())));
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
