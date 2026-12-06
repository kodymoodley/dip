package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.semanticweb.owlapi.model.OWLAxiom;

/// The result of ranking a knowledge base (`ComputeRanking`, docs/algorithms.md, Section 4).
///
/// The defaults of rank 0 are the most typical. A default has infinite rank when no model of the
/// knowledge base has an element that satisfies its antecedent. Such a default is added to the
/// strict axioms as `antecedent ⊑ consequent`. Users see these defaults as "totally
/// exceptional".
///
/// Instances are immutable and safe to share between threads.
///
/// @param strictAxioms the strict axioms T*: the strict axioms of the knowledge base, together
///     with `C ⊑ D` for each default `C ⊑~ D` of infinite rank
/// @param ranks the defaults of each finite rank, from rank 0 up; no rank is empty
/// @param infiniteRank the defaults of infinite rank
public record Ranking(
    Set<OWLAxiom> strictAxioms, List<List<Default>> ranks, List<Default> infiniteRank) {

  /// Makes a ranking from its parts, keeping the order of every collection.
  ///
  /// @throws NullPointerException if any argument or element is null
  /// @throws IllegalArgumentException if a rank is empty or a default appears more than once
  public Ranking {
    strictAxioms = orderedCopy(strictAxioms);
    ranks = ranks.stream().map(List::copyOf).toList();
    infiniteRank = List.copyOf(infiniteRank);
    Set<Default> seen = new HashSet<>();
    for (List<Default> rank : ranks) {
      if (rank.isEmpty()) {
        throw new IllegalArgumentException("A rank cannot be empty: " + ranks);
      }
      requireNew(rank, seen);
    }
    requireNew(infiniteRank, seen);
  }

  /// The highest finite rank, n in docs/algorithms.md.
  ///
  /// @return the index of the last rank, or -1 when there are no defaults of finite rank
  public int highestRank() {
    return ranks.size() - 1;
  }

  /// The defaults of rank `i` and higher, Eᵢ in docs/algorithms.md. Empty when `i` is above the
  /// highest rank.
  ///
  /// @throws IllegalArgumentException if `i` is negative
  List<Default> fromRank(int i) {
    if (i < 0) {
      throw new IllegalArgumentException("A rank cannot be negative: " + i);
    }
    List<Default> result = new ArrayList<>();
    for (List<Default> rank : ranks.subList(Math.min(i, ranks.size()), ranks.size())) {
      result.addAll(rank);
    }
    return result;
  }

  private static void requireNew(List<Default> defaults, Set<Default> seen) {
    for (Default d : defaults) {
      if (!seen.add(d)) {
        throw new IllegalArgumentException("A default appears more than once: " + d);
      }
    }
  }

  private static Set<OWLAxiom> orderedCopy(Set<OWLAxiom> axioms) {
    LinkedHashSet<OWLAxiom> copy = new LinkedHashSet<>();
    for (OWLAxiom axiom : axioms) {
      copy.add(Objects.requireNonNull(axiom, "axiom"));
    }
    return Collections.unmodifiableSequencedSet(copy);
  }
}
