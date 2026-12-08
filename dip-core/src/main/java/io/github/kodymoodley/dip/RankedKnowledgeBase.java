package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// A knowledge base after ranking, with a classical checker loaded with the strict axioms T* of
/// the ranking. The closures are answered from here.
///
/// Holds a reasoner, so close it when it is no longer needed. Not thread-safe, because the
/// reasoner is not. Confine each instance to one thread.
final class RankedKnowledgeBase implements AutoCloseable {

  private final Ranking ranking;
  private final EntailmentChecker strictChecker;
  private final boolean consistent;

  private RankedKnowledgeBase(
      Ranking ranking, EntailmentChecker strictChecker, boolean consistent) {
    this.ranking = ranking;
    this.strictChecker = strictChecker;
    this.consistent = consistent;
  }

  /// Ranks the knowledge base with `ComputeRanking` (docs/algorithms.md, Section 4) and checks
  /// whether it is consistent (Section 5).
  ///
  /// The outer loop repeats: once the defaults of infinite rank are added to the strict axioms,
  /// further defaults can turn out to have infinite rank (TOCL Example 4, ISWC Example 2).
  ///
  /// @throws NullPointerException if an argument is null
  /// @throws ReasonerFailureException if the reasoner fails
  static RankedKnowledgeBase of(KnowledgeBase knowledgeBase, CheckedReasonerFactory factory) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(factory, "factory");
    Set<OWLAxiom> strictAxioms = new LinkedHashSet<>(knowledgeBase.strictAxioms());
    List<Default> remaining = List.copyOf(knowledgeBase.defaults());
    List<Default> infiniteRank = new ArrayList<>();
    EntailmentChecker checker = EntailmentChecker.of(factory, strictAxioms);
    // The checker is closed on every way out except a normal return, which hands it over. A
    // finally block, unlike a catch, also covers errors such as StackOverflowError.
    boolean handedOver = false;
    try {
      while (true) {
        List<List<Default>> sequence = exceptionalitySequence(checker, remaining);
        List<Default> totallyExceptional = sequence.getLast();
        if (totallyExceptional.isEmpty()) {
          // The defaults of infinite rank are found pass by pass. Putting them in the order of
          // the knowledge base makes the ranking the same as one read back by SavedRanking.
          var ranking =
              new Ranking(
                  strictAxioms,
                  ranksOf(sequence),
                  Ordered.intersection(knowledgeBase.defaults(), infiniteRank));
          var ranked =
              new RankedKnowledgeBase(
                  ranking, checker, knowledgeBaseIsConsistent(checker, knowledgeBase.assertions()));
          handedOver = true;
          return ranked;
        }
        infiniteRank.addAll(totallyExceptional);
        List<OWLAxiom> added =
            totallyExceptional.stream().<OWLAxiom>map(Default::asSubClassOf).toList();
        strictAxioms.addAll(added);
        // The new checker becomes current before the old one is closed, so that the finally
        // block closes the right one whichever step fails.
        EntailmentChecker previous = checker;
        checker = checker.with(added);
        previous.close();
        remaining = Ordered.without(remaining, totallyExceptional);
      }
    } finally {
      if (!handedOver) {
        checker.close();
      }
    }
  }

  /// A ranked knowledge base with a ranking computed before, for example a saved one, so that
  /// the knowledge base is not ranked again. Only checks whether it is consistent (Section 5).
  ///
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the ranking does not have the defaults and strict
  ///     axioms of the knowledge base
  /// @throws ReasonerFailureException if the reasoner fails
  static RankedKnowledgeBase of(
      KnowledgeBase knowledgeBase, Ranking ranking, CheckedReasonerFactory factory) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(ranking, "ranking");
    Objects.requireNonNull(factory, "factory");
    if (!ranking.matches(knowledgeBase)) {
      throw new IllegalArgumentException("The ranking is not a ranking of this knowledge base");
    }
    EntailmentChecker checker = EntailmentChecker.of(factory, ranking.strictAxioms());
    boolean handedOver = false;
    try {
      var ranked =
          new RankedKnowledgeBase(
              ranking, checker, knowledgeBaseIsConsistent(checker, knowledgeBase.assertions()));
      handedOver = true;
      return ranked;
    } finally {
      if (!handedOver) {
        checker.close();
      }
    }
  }

  /// The ranking.
  Ranking ranking() {
    return ranking;
  }

  /// Whether the knowledge base is consistent: T* is consistent and, if there are assertions,
  /// so is T* together with them (docs/algorithms.md, Section 5).
  boolean isConsistent() {
    return consistent;
  }

  /// Whether a set of defaults fits a concept: the concept stays satisfiable with respect to T*
  /// when the materialisations of the defaults apply to it (docs/algorithms.md, Sections 3 and 7).
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean fits(Collection<Default> defaults, OWLClassExpression concept) {
    return fits(strictChecker, defaults, concept);
  }

  /// The rank of a concept: the least i from 0 to n + 1 such that the defaults of rank i and
  /// higher fit it, or infinite when it is unsatisfiable with respect to T* (docs/algorithms.md,
  /// Section 4). The defaults of rank n + 1 and higher form the empty set, which fits every
  /// satisfiable concept.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  Rank rankOf(OWLClassExpression concept) {
    if (!isSatisfiable(concept)) {
      return new Rank.Infinite();
    }
    return new Rank.Finite(DefaultSelection.firstFittingRank(ranking, d -> fits(d, concept)));
  }

  /// Whether the concept is satisfiable with respect to T*, that is, whether its rank is finite.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean isSatisfiable(OWLClassExpression concept) {
    return strictChecker.isSatisfiable(Objects.requireNonNull(concept, "concept"));
  }

  /// Whether T* entails `sub ⊑ sup` (docs/algorithms.md, Section 6.1).
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entailsSubsumption(OWLClassExpression sub, OWLClassExpression sup) {
    return strictChecker.entails(sub, sup);
  }

  /// Whether T* entails `⊓S̄ ⊓ sub ⊑ sup`, where S is `defaults`: whether `sup` follows for a
  /// `sub` to which the defaults apply.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entailsWithDefaults(
      Collection<Default> defaults, OWLClassExpression sub, OWLClassExpression sup) {
    return strictChecker.entails(withDefaultsApplied(defaults, sub), sup);
  }

  /// Whether T* together with the axioms is consistent. Loads a new reasoner for each call.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean isConsistentWith(Collection<? extends OWLAxiom> axioms) {
    return isConsistentWith(strictChecker, axioms);
  }

  /// Whether T* together with the assertions entails `concept(individual)`, that is, whether
  /// adding `(¬concept)(individual)` makes them inconsistent. Loads a new reasoner for each call.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entailsInstance(
      Collection<OWLAxiom> assertions, OWLNamedIndividual individual, OWLClassExpression concept) {
    List<OWLAxiom> withDenial = new ArrayList<>(assertions);
    withDenial.add(
        Concepts.factory()
            .getOWLClassAssertionAxiom(Concepts.simplified(Concepts.not(concept)), individual));
    return !isConsistentWith(withDenial);
  }

  /// Disposes of the reasoner. This instance must not be used afterwards.
  @Override
  public void close() {
    strictChecker.close();
  }

  private static boolean fits(
      EntailmentChecker checker, Collection<Default> defaults, OWLClassExpression concept) {
    return checker.isSatisfiable(withDefaultsApplied(defaults, concept));
  }

  /// `⊓S̄ ⊓ concept`: the concept with the materialisations of the defaults S applied to it.
  private static OWLClassExpression withDefaultsApplied(
      Collection<Default> defaults, OWLClassExpression concept) {
    return Concepts.and(List.of(Default.conjunctionOfMaterialisations(defaults), concept));
  }

  /// E₀ = `defaults`, Eᵢ₊₁ = the defaults in Eᵢ whose antecedent Eᵢ does not fit, up to and
  /// including the first Eₘ with Eₘ₊₁ = Eₘ (docs/algorithms.md, Sections 3 and 4).
  private static List<List<Default>> exceptionalitySequence(
      EntailmentChecker checker, List<Default> defaults) {
    List<List<Default>> sequence = new ArrayList<>();
    sequence.add(defaults);
    while (true) {
      List<Default> current = sequence.getLast();
      List<Default> exceptional =
          current.stream().filter(d -> !fits(checker, current, d.antecedent())).toList();
      if (exceptional.size() == current.size()) {
        return sequence;
      }
      sequence.add(exceptional);
    }
  }

  /// Dⱼ = Eⱼ \ Eⱼ₊₁ for each j below the last element of the sequence.
  private static List<List<Default>> ranksOf(List<List<Default>> sequence) {
    List<List<Default>> ranks = new ArrayList<>();
    for (int j = 0; j < sequence.size() - 1; j++) {
      ranks.add(Ordered.without(sequence.get(j), sequence.get(j + 1)));
    }
    return ranks;
  }

  /// Whether the knowledge base is consistent: T* is, and so is T* with the assertions
  /// (docs/algorithms.md, Section 5).
  private static boolean knowledgeBaseIsConsistent(
      EntailmentChecker strictChecker, Set<OWLAxiom> assertions) {
    return strictChecker.isConsistent()
        && (assertions.isEmpty() || isConsistentWith(strictChecker, assertions));
  }

  /// Whether T*, which `strictChecker` holds, is consistent together with the axioms.
  private static boolean isConsistentWith(
      EntailmentChecker strictChecker, Collection<? extends OWLAxiom> axioms) {
    try (var withAxioms = strictChecker.with(axioms)) {
      return withAxioms.isConsistent();
    }
  }
}
