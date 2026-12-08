package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/// The defaults that rational, relevant and lexicographic closure apply to a subject
/// (docs/algorithms.md, Section 7, "What a closure chooses").
///
/// Each closure uses its subject only through one test: whether a set of defaults fits it. For
/// a concept C, a set fits when C stays satisfiable with the materialisations of the defaults
/// applied to it; for an individual, when the assertions stay consistent. So each method here
/// takes the test, not the subject, and serves both. Every method requires that the empty set
/// fits, that is, that the subject itself is satisfiable or consistent, and that the test is
/// monotonic: every subset of a fitting set fits.
///
/// Preferential closure is not here: it is computed by ranking again (docs/algorithms.md,
/// Section 6.3).
///
/// Stateless and safe to use from any thread, if the fits test is.
final class DefaultSelection {

  private DefaultSelection() {}

  /// The sets of defaults that a closure applies to a subject: one set for rational and relevant
  /// closure, and one for each basis for lexicographic closure. A conclusion follows when it
  /// follows from every set (docs/algorithms.md, Section 7).
  ///
  /// @throws IllegalArgumentException for preferential closure, which does not choose defaults
  ///     but ranks the knowledge base again (docs/algorithms.md, Section 6.3)
  static List<List<Default>> choices(
      Closure closure, Ranking ranking, Predicate<Collection<Default>> fits) {
    return switch (closure) {
      case PREFERENTIAL ->
          throw new IllegalArgumentException(
              "Preferential closure does not choose defaults; it ranks the knowledge base again");
      case RATIONAL -> List.of(rational(ranking, fits));
      case BASIC_RELEVANT -> List.of(basicRelevant(ranking, fits));
      case MINIMAL_RELEVANT -> List.of(minimalRelevant(ranking, fits));
      case LEXICOGRAPHIC -> lexicographicBases(ranking, fits);
    };
  }

  /// The least i from 0 to n + 1 such that the defaults of rank i and higher fit. The defaults
  /// of rank n + 1 and higher form the empty set, which fits.
  ///
  /// Found by binary search (docs/algorithms.md, Section 8): the defaults of rank i + 1 and
  /// higher are a subset of those of rank i and higher, so once they fit, every later set
  /// fits too.
  static int firstFittingRank(Ranking ranking, Predicate<Collection<Default>> fits) {
    int low = 0;
    int high = ranking.highestRank() + 1;
    while (low < high) {
      int middle = (low + high) >>> 1;
      if (fits.test(ranking.fromRank(middle))) {
        high = middle;
      } else {
        low = middle + 1;
      }
    }
    return low;
  }

  /// Rational closure: the defaults of rank i and higher, for the least i at which they fit
  /// (TOCL Definition 27).
  static List<Default> rational(Ranking ranking, Predicate<Collection<Default>> fits) {
    return ranking.fromRank(firstFittingRank(ranking, fits));
  }

  /// Lexicographic closure: every basis, that is, every fitting set of defaults that is largest
  /// in the lexicographic order (RelC Definition 7; docs/algorithms.md, Section 6.5).
  ///
  /// Sets are compared by how many defaults they have of rank n, then of rank n − 1, and so on.
  /// The bases are built from rank n down to rank 0. At each rank, every partial basis so far is
  /// extended by every subset of that rank, and only the extensions whose subset is largest over
  /// all partial bases are kept. So a tie at a higher rank is decided by the lower ranks.
  /// "Largest" counts defaults; it is not maximal by inclusion.
  static List<List<Default>> lexicographicBases(
      Ranking ranking, Predicate<Collection<Default>> fits) {
    List<List<Default>> partialBases = List.of(List.of());
    for (int k = ranking.highestRank(); k >= 0; k--) {
      List<Default> rank = ranking.ranks().get(k);
      // The subsets of each size are built once per rank and shared by every partial basis.
      Map<Integer, List<List<Default>>> subsetsBySize = new HashMap<>();
      List<List<Default>> best = new ArrayList<>();
      int bestSize = 0;
      for (List<Default> partial : partialBases) {
        for (int size = rank.size(); size >= bestSize; size--) {
          List<List<Default>> subsets =
              subsetsBySize.computeIfAbsent(size, n -> Subsets.ofSize(rank, n));
          for (List<Default> subset : subsets) {
            List<Default> candidate = new ArrayList<>(partial);
            candidate.addAll(subset);
            if (fits.test(candidate)) {
              if (size > bestSize || best.isEmpty()) {
                best.clear();
                bestSize = size;
              }
              best.add(List.copyOf(candidate));
            }
          }
        }
      }
      partialBases = best;
    }
    return partialBases;
  }

  /// Basic relevant closure: every default minus those that RelC Algorithm 3 removes.
  static List<Default> basicRelevant(Ranking ranking, Predicate<Collection<Default>> fits) {
    return keptByRelevantLoop(ranking, Justifications.all(ranking.fromRank(0), fits));
  }

  /// Minimal relevant closure: every default minus those that RelC Algorithm 4 removes. Only
  /// the lowest-ranked part of each justification counts.
  static List<Default> minimalRelevant(Ranking ranking, Predicate<Collection<Default>> fits) {
    List<Set<Default>> lowestParts = new ArrayList<>();
    for (Set<Default> justification : Justifications.all(ranking.fromRank(0), fits)) {
      lowestParts.add(lowestRankedPart(ranking, justification));
    }
    return keptByRelevantLoop(ranking, lowestParts);
  }

  /// The loop of RelC Algorithms 3 and 4: going up from rank 0, remove the defaults of that rank
  /// that are in some conflict, until every conflict has lost a default. The conflicts are the
  /// justifications (Algorithm 3) or their lowest-ranked parts (Algorithm 4). The guard on the
  /// rank is not in the paper; it only matters when the empty set is a justification, which the
  /// requirement that the empty set fits rules out (docs/algorithms.md, Section 6.6).
  private static List<Default> keptByRelevantLoop(Ranking ranking, List<Set<Default>> conflicts) {
    Set<Default> relevant = new HashSet<>();
    for (Set<Default> conflict : conflicts) {
      relevant.addAll(conflict);
    }
    List<Default> kept = new ArrayList<>(ranking.fromRank(0));
    Set<Default> removed = new HashSet<>();
    for (int i = 0;
        i <= ranking.highestRank()
            && !kept.isEmpty()
            && someConflictHasNoRemovedDefault(conflicts, removed);
        i++) {
      List<Default> toRemove = ranking.ranks().get(i).stream().filter(relevant::contains).toList();
      kept.removeAll(toRemove);
      removed.addAll(toRemove);
    }
    return List.copyOf(kept);
  }

  private static boolean someConflictHasNoRemovedDefault(
      List<Set<Default>> conflicts, Set<Default> removed) {
    return conflicts.stream().anyMatch(c -> c.stream().noneMatch(removed::contains));
  }

  /// The defaults of the justification that have its lowest rank (RelC Definition 5).
  private static Set<Default> lowestRankedPart(Ranking ranking, Set<Default> justification) {
    for (List<Default> rank : ranking.ranks()) {
      Set<Default> part = new HashSet<>(rank);
      part.retainAll(justification);
      if (!part.isEmpty()) {
        return Set.copyOf(part);
      }
    }
    return Set.of();
  }
}
