package io.github.kodymoodley.dip.reference;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// Defeasible reasoning computed straight from the published definitions, with no optimisation.
///
/// Sources, by method:
/// - [#rank]: `ComputeRanking`, Britz et al. 2020 (TOCL), Section 5.2.
/// - [#preferential]: Definition 10, same paper, through Lemmas 6 and 10.
/// - [#rational]: Definition 27 (rational deduction), same paper.
/// - [#lexicographic]: Definition 7, Casini et al. 2014 (Relevant Closure), with rank n compared
///   first, as in Lehmann 1995.
/// - [#relevant]: Algorithms 3 and 4, Casini et al. 2014 (Relevant Closure).
/// - [#extensions]: Definition 6, Casini et al. 2013 (Rational Closure for the ABox), and the
///   same construction for the other closures (docs/algorithms.md, Section 7).
///
/// Each closure is written once, against a test that says whether a set of defaults fits the
/// subject. For a query `C |~ D` the subject is the concept C. For an individual it is the
/// individual as the ABox built so far describes it.
///
/// Every check builds a new ontology and a new HermiT reasoner. Justifications and lexicographic
/// bases are found by trying subsets. Use it only on small knowledge bases.
final class ReferenceReasoner {

  /// The closures that can draw conclusions about individuals. Preferential closure has no
  /// ABox procedure yet (docs/algorithms.md, Section 10).
  enum AboxClosure {
    RATIONAL,
    BASIC_RELEVANT,
    MINIMAL_RELEVANT,
    LEXICOGRAPHIC
  }

  /// The ABox closure with the given name, as the test cases name them: `rational`,
  /// `basicRelevant`, `minimalRelevant` or `lexicographic`.
  ///
  /// @throws IllegalArgumentException if the name is not one of these
  static AboxClosure aboxClosure(String name) {
    return switch (name) {
      case "rational" -> AboxClosure.RATIONAL;
      case "basicRelevant" -> AboxClosure.BASIC_RELEVANT;
      case "minimalRelevant" -> AboxClosure.MINIMAL_RELEVANT;
      case "lexicographic" -> AboxClosure.LEXICOGRAPHIC;
      default -> throw new IllegalArgumentException("Unknown ABox closure " + name);
    };
  }

  /// The result of `ComputeRanking`: the strict part with all implicit strict knowledge moved
  /// into it, the defaults of each finite rank, and the defaults found to have infinite rank.
  record Ranking(Set<OWLAxiom> strict, List<List<Default>> ranks, List<Default> infinite) {
    Ranking {
      strict = Set.copyOf(strict);
      ranks = ranks.stream().map(List::copyOf).toList();
      infinite = List.copyOf(infinite);
    }

    /// Index of the highest finite rank, or -1 when there are no defaults.
    int top() {
      return ranks.size() - 1;
    }

    /// The defaults of rank `i` and higher. Empty for `i > top()`.
    List<Default> fromRank(int i) {
      return ranks.subList(Math.min(i, ranks.size()), ranks.size()).stream()
          .flatMap(List::stream)
          .toList();
    }
  }

  /// The rank of a concept: a number from 0 to `top() + 1`, or infinite when it is unsatisfiable.
  sealed interface ConceptRank {
    record Finite(int value) implements ConceptRank {}

    record Infinite() implements ConceptRank {}
  }

  private final KnowledgeBase kb;
  private final Classical classical;
  private final OWLDataFactory df;
  private final Ranking ranking;

  ReferenceReasoner(KnowledgeBase kb, Classical classical) {
    this.kb = kb;
    this.classical = classical;
    this.df = classical.dataFactory();
    this.ranking = rank();
  }

  private ReferenceReasoner(KnowledgeBase kb, Classical classical, Ranking ranking) {
    this.kb = kb;
    this.classical = classical;
    this.df = classical.dataFactory();
    this.ranking = ranking;
  }

  /// The same knowledge base with another ABox. The ranking does not depend on the ABox, so
  /// it is reused.
  ReferenceReasoner withAbox(Set<OWLAxiom> abox) {
    return new ReferenceReasoner(
        new KnowledgeBase(kb.strict(), kb.defaults(), abox), classical, ranking);
  }

  Ranking ranking() {
    return ranking;
  }

  /// Consistent when the strict part is consistent, together with the ABox if there is one.
  boolean consistent() {
    return classical.consistent(ranking.strict())
        && classical.consistent(union(ranking.strict(), kb.abox()));
  }

  private Ranking rank() {
    Set<OWLAxiom> strict = new LinkedHashSet<>(kb.strict());
    List<Default> remaining = new ArrayList<>(kb.defaults());
    List<Default> infinite = new ArrayList<>();
    while (true) {
      List<List<Default>> sequence = exceptionalitySequence(strict, remaining);
      List<Default> fixedPoint = sequence.getLast();
      if (fixedPoint.isEmpty()) {
        List<List<Default>> ranks = new ArrayList<>();
        for (int j = 0; j < sequence.size() - 1; j++) {
          List<Default> rank = new ArrayList<>(sequence.get(j));
          rank.removeAll(sequence.get(j + 1));
          ranks.add(rank);
        }
        return new Ranking(strict, ranks, infinite);
      }
      infinite.addAll(fixedPoint);
      for (Default d : fixedPoint) {
        strict.add(d.asSubClassOf(df));
      }
      remaining.removeAll(fixedPoint);
    }
  }

  /// `E_0 = defaults`, `E_{i+1} = Exceptional(E_i)`, up to and including the fixed point.
  private List<List<Default>> exceptionalitySequence(Set<OWLAxiom> strict, List<Default> defaults) {
    List<List<Default>> sequence = new ArrayList<>();
    sequence.add(defaults);
    while (true) {
      List<Default> current = sequence.getLast();
      List<Default> next =
          current.stream().filter(d -> excludes(strict, current, d.antecedent())).toList();
      if (new HashSet<>(next).equals(new HashSet<>(current))) {
        return sequence;
      }
      sequence.add(next);
    }
  }

  /// `strict |= conj(materialisations of defaults) SubClassOf not concept`.
  private boolean excludes(
      Set<OWLAxiom> strict, List<Default> defaults, OWLClassExpression concept) {
    return classical.unsatisfiable(
        strict, df.getOWLObjectIntersectionOf(conjunction(defaults), concept));
  }

  private OWLClassExpression conjunction(List<Default> defaults) {
    if (defaults.isEmpty()) {
      return df.getOWLThing();
    }
    return df.getOWLObjectIntersectionOf(
        defaults.stream().map(d -> d.materialisation(df)).toList());
  }

  /// Definition 26, with the empty set as the last element of the sequence, so a satisfiable
  /// concept that conflicts with every rank gets rank `top() + 1`.
  ConceptRank conceptRank(OWLClassExpression concept) {
    if (classical.unsatisfiable(ranking.strict(), concept)) {
      return new ConceptRank.Infinite();
    }
    return new ConceptRank.Finite(firstFittingRank(fitsConcept(concept)));
  }

  /// The least i such that the defaults of rank i and higher fit, or `top() + 1` when none do.
  /// The defaults of rank `top() + 1` and higher form the empty set, which always fits.
  private int firstFittingRank(Predicate<List<Default>> fits) {
    for (int i = 0; i <= ranking.top(); i++) {
      if (fits.test(ranking.fromRank(i))) {
        return i;
      }
    }
    return ranking.top() + 1;
  }

  /// A set of defaults fits a concept when the concept stays satisfiable with their
  /// materialisations applied to it (the local check, docs/algorithms.md, Section 3).
  private Predicate<List<Default>> fitsConcept(OWLClassExpression concept) {
    return defaults -> !excludes(ranking.strict(), defaults, concept);
  }

  /// `C SubClassOf D` holds in every closure exactly when the strict part entails it.
  boolean classical(OWLClassExpression sub, OWLClassExpression sup) {
    return classical.entails(ranking.strict(), df.getOWLSubClassOfAxiom(sub, sup));
  }

  /// Whether `sub |~ sup` follows in the closure with the given name, as the test cases name
  /// them: `preferential`, `rational`, `basicRelevant`, `minimalRelevant` or `lexicographic`.
  ///
  /// @throws IllegalArgumentException if the name is not one of these
  boolean entailsDefault(String closure, OWLClassExpression sub, OWLClassExpression sup) {
    return switch (closure) {
      case "preferential" -> preferential(sub, sup);
      case "rational" -> rational(sub, sup);
      case "basicRelevant" -> relevant(sub, sup, false);
      case "minimalRelevant" -> relevant(sub, sup, true);
      case "lexicographic" -> lexicographic(sub, sup);
      default -> throw new IllegalArgumentException("Unknown closure " + closure);
    };
  }

  /// Preferential entailment, TOCL Definition 10. `C |~ D` follows exactly when C has infinite
  /// rank in the knowledge base with `C |~ not D` added (see docs/algorithms.md, Section 6.3).
  /// The ranking is computed again for each query, because the added default changes it.
  boolean preferential(OWLClassExpression sub, OWLClassExpression sup) {
    List<Default> defaults =
        concat(kb.defaults(), List.of(new Default(sub, df.getOWLObjectComplementOf(sup))));
    var extended =
        new ReferenceReasoner(new KnowledgeBase(kb.strict(), defaults, Set.of()), classical);
    return switch (extended.conceptRank(sub)) {
      case ConceptRank.Infinite() -> true;
      case ConceptRank.Finite(_) -> false;
    };
  }

  /// Definition 27.
  boolean rational(OWLClassExpression sub, OWLClassExpression sup) {
    return switch (conceptRank(sub)) {
      case ConceptRank.Infinite() -> true;
      case ConceptRank.Finite(int i) -> follows(ranking.fromRank(i), sub, sup);
    };
  }

  /// Definition 7: `C |~ D` when every lexicographic basis for C gives D.
  boolean lexicographic(OWLClassExpression sub, OWLClassExpression sup) {
    if (classical.unsatisfiable(ranking.strict(), sub)) {
      return true;
    }
    return lexicographicBases(fitsConcept(sub)).stream()
        .allMatch(basis -> follows(basis, sub, sup));
  }

  /// Definition 7 read directly: of all the subsets of the defaults that fit, the bases are those
  /// whose counts of defaults per rank, compared from rank `top()` down, are largest. Every
  /// subset is listed, largest first. A subset of a fitting set found earlier is skipped without
  /// a test: it has fewer defaults in some rank and no more in any, so it is never largest. This
  /// uses no property of the fits test, so it does not depend on the rank-by-rank search that
  /// the library uses (docs/algorithms.md, Section 6.5).
  private List<List<Default>> lexicographicBases(Predicate<List<Default>> fits) {
    List<List<Default>> fitting = new ArrayList<>();
    for (List<Default> subset : subsetsLargestFirst(ranking.fromRank(0))) {
      boolean insideFittingSet = false;
      for (List<Default> found : fitting) {
        insideFittingSet |= found.containsAll(subset);
      }
      if (!insideFittingSet && fits.test(subset)) {
        fitting.add(subset);
      }
    }
    List<List<Default>> bases = new ArrayList<>();
    int[] bestCounts = new int[0];
    for (List<Default> candidate : fitting) {
      int[] counts = countsPerRank(candidate);
      int order = bases.isEmpty() ? 1 : Arrays.compare(counts, bestCounts);
      if (order > 0) {
        bases.clear();
        bestCounts = counts;
      }
      if (order >= 0) {
        bases.add(candidate);
      }
    }
    return bases;
  }

  /// How many of the defaults are in each rank, from rank `top()` down to rank 0.
  private int[] countsPerRank(List<Default> defaults) {
    int[] counts = new int[ranking.top() + 1];
    for (int k = ranking.top(); k >= 0; k--) {
      for (Default d : ranking.ranks().get(k)) {
        if (defaults.contains(d)) {
          counts[ranking.top() - k]++;
        }
      }
    }
    return counts;
  }

  /// Algorithm 3 (`minimal` false) and Algorithm 4 (`minimal` true).
  boolean relevant(OWLClassExpression sub, OWLClassExpression sup, boolean minimal) {
    if (classical.unsatisfiable(ranking.strict(), sub)) {
      return true;
    }
    return follows(keptByRelevantLoop(fitsConcept(sub), minimal), sub, sup);
  }

  /// The defaults that Algorithm 3 (`minimal` false) or Algorithm 4 (`minimal` true) keeps.
  /// The empty set must fit, which the callers make sure of.
  private List<Default> keptByRelevantLoop(Predicate<List<Default>> fits, boolean minimal) {
    List<Set<Default>> sets = new ArrayList<>();
    for (Set<Default> justification : justifications(fits)) {
      sets.add(minimal ? lowestRanked(justification) : justification);
    }
    Set<Default> relevantDefaults = new HashSet<>();
    for (Set<Default> set : sets) {
      relevantDefaults.addAll(set);
    }

    List<Default> kept = new ArrayList<>(ranking.fromRank(0));
    Set<Default> removed = new HashSet<>();
    for (int i = 0;
        i <= ranking.top() && !kept.isEmpty() && someConflictHasNoRemovedDefault(sets, removed);
        i++) {
      List<Default> toRemove =
          ranking.ranks().get(i).stream().filter(relevantDefaults::contains).toList();
      kept.removeAll(toRemove);
      removed.addAll(toRemove);
    }
    return kept;
  }

  /// Every minimal set of defaults that does not fit. For a concept these are the
  /// justifications of Corollary 1, Casini et al. 2014. Found by trying subsets from smallest
  /// to largest.
  private List<Set<Default>> justifications(Predicate<List<Default>> fits) {
    List<Default> all = ranking.fromRank(0);
    List<Set<Default>> found = new ArrayList<>();
    for (int size = 0; size <= all.size(); size++) {
      for (List<Default> subset : subsetsOfSize(all, size)) {
        Set<Default> candidate = Set.copyOf(subset);
        boolean containsKnown = found.stream().anyMatch(candidate::containsAll);
        if (!containsKnown && !fits.test(subset)) {
          found.add(candidate);
        }
      }
    }
    return found;
  }

  private Set<Default> lowestRanked(Set<Default> justification) {
    for (List<Default> rank : ranking.ranks()) {
      Set<Default> inRank = new HashSet<>(rank);
      inRank.retainAll(justification);
      if (!inRank.isEmpty()) {
        return inRank;
      }
    }
    return Set.of();
  }

  private static boolean someConflictHasNoRemovedDefault(
      List<Set<Default>> sets, Set<Default> removed) {
    return sets.stream().anyMatch(s -> s.stream().noneMatch(removed::contains));
  }

  /// `strict |= conj(defaults) and sub SubClassOf sup`.
  private boolean follows(List<Default> defaults, OWLClassExpression sub, OWLClassExpression sup) {
    return classical.entails(
        ranking.strict(),
        df.getOWLSubClassOfAxiom(df.getOWLObjectIntersectionOf(conjunction(defaults), sub), sup));
  }

  /// Definition 6 for any of the closures, duplicates removed. For each linear order of the
  /// named individuals, each individual in turn gets the defaults that the closure would apply
  /// to a concept, with the fits test of [#fitsIndividual]. Lexicographic closure can offer
  /// several sets of defaults for one individual; each one leads to its own extension.
  Set<Set<OWLAxiom>> extensions(AboxClosure closure) {
    List<OWLNamedIndividual> individuals =
        kb.abox().stream()
            .flatMap(OWLAxiom::individualsInSignature)
            .distinct()
            .sorted(Comparator.comparing(OWLNamedIndividual::getIRI))
            .toList();
    Set<Set<OWLAxiom>> extensions = new LinkedHashSet<>();
    for (List<OWLNamedIndividual> order : permutations(individuals)) {
      extensions.addAll(extend(closure, order, kb.abox()));
    }
    return extensions;
  }

  /// The extensions reached from `assertions` by giving defaults to the individuals in
  /// `order`, first to last.
  private Set<Set<OWLAxiom>> extend(
      AboxClosure closure, List<OWLNamedIndividual> order, Set<OWLAxiom> assertions) {
    if (order.isEmpty()) {
      return Set.of(Set.copyOf(assertions));
    }
    OWLNamedIndividual individual = order.getFirst();
    Set<Set<OWLAxiom>> result = new LinkedHashSet<>();
    for (List<Default> chosen : choices(closure, fitsIndividual(assertions, individual))) {
      result.addAll(
          extend(
              closure,
              order.subList(1, order.size()),
              union(assertions, typical(chosen, individual))));
    }
    return result;
  }

  /// The sets of defaults that a closure gives to one subject. Only lexicographic closure can
  /// give more than one.
  private List<List<Default>> choices(AboxClosure closure, Predicate<List<Default>> fits) {
    return switch (closure) {
      case RATIONAL -> List.of(ranking.fromRank(firstFittingRank(fits)));
      case BASIC_RELEVANT -> List.of(keptByRelevantLoop(fits, false));
      case MINIMAL_RELEVANT -> List.of(keptByRelevantLoop(fits, true));
      case LEXICOGRAPHIC -> lexicographicBases(fits);
    };
  }

  /// A set of defaults fits an individual when the strict part, the ABox built so far, and the
  /// assertion that the individual satisfies their materialisations are consistent together.
  private Predicate<List<Default>> fitsIndividual(
      Set<OWLAxiom> assertions, OWLNamedIndividual individual) {
    return defaults ->
        classical.consistent(
            union(union(ranking.strict(), assertions), typical(defaults, individual)));
  }

  /// The assertion that the individual satisfies the materialisations, or nothing for no defaults.
  private Set<OWLAxiom> typical(List<Default> defaults, OWLNamedIndividual individual) {
    if (defaults.isEmpty()) {
      return Set.of();
    }
    return Set.of(df.getOWLClassAssertionAxiom(conjunction(defaults), individual));
  }

  boolean instanceIn(
      Set<OWLAxiom> extension, OWLNamedIndividual individual, OWLClassExpression concept) {
    return classical.entails(
        union(ranking.strict(), extension), df.getOWLClassAssertionAxiom(concept, individual));
  }

  private static <T> List<List<T>> permutations(List<T> items) {
    if (items.isEmpty()) {
      return List.of(List.of());
    }
    List<List<T>> result = new ArrayList<>();
    for (T first : items) {
      List<T> rest = new ArrayList<>(items);
      rest.remove(first);
      for (List<T> tail : permutations(rest)) {
        result.add(concat(List.of(first), tail));
      }
    }
    return result;
  }

  private static <T> List<List<T>> subsetsLargestFirst(List<T> items) {
    List<List<T>> result = new ArrayList<>();
    for (int size = items.size(); size >= 0; size--) {
      result.addAll(subsetsOfSize(items, size));
    }
    return result;
  }

  private static <T> List<List<T>> subsetsOfSize(List<T> items, int size) {
    List<List<T>> result = new ArrayList<>();
    for (int mask = 0; mask < (1 << items.size()); mask++) {
      if (Integer.bitCount(mask) == size) {
        List<T> subset = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
          if ((mask & (1 << i)) != 0) {
            subset.add(items.get(i));
          }
        }
        result.add(subset);
      }
    }
    return result;
  }

  private static <T> List<T> concat(List<T> a, List<T> b) {
    List<T> result = new ArrayList<>(a);
    result.addAll(b);
    return result;
  }

  private static <T> Set<T> union(Set<T> a, Set<T> b) {
    Set<T> result = new LinkedHashSet<>(a);
    result.addAll(b);
    return result;
  }
}
