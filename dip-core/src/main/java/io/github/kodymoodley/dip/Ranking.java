package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.SequencedSet;
import java.util.Set;
import org.semanticweb.owlapi.model.OWLAxiom;

/// The result of ranking a knowledge base (`ComputeRanking`, docs/algorithms.md, Section 4).
///
/// The defaults of rank 0 are the most typical. A default has infinite rank when no model of the
/// knowledge base has an element that satisfies its antecedent. Such a default is added to the
/// strict axioms as `antecedent ⊑ consequent`. Users see these defaults as "totally
/// exceptional".
///
/// Rankings come only from DIP: from [DefeasibleReasoner#ranking] and [SavedRanking]. A ranking
/// knows which knowledge base it was computed for, and [DefeasibleReasoner] refuses it for any
/// other. That is why this is a class with no public constructor rather than a record: a ranking
/// built by hand, with a default on the wrong rank, would give wrong answers without any error.
///
/// Two rankings are equal when they have the same strict axioms, the same defaults on each rank
/// and the same knowledge base; the order inside each rank does not matter. Instances are
/// immutable and safe to share between threads.
public final class Ranking {

  private final String knowledgeBaseFingerprint;
  private final SequencedSet<OWLAxiom> strictAxioms;
  private final List<SequencedSet<Default>> ranks;
  private final SequencedSet<Default> infiniteRank;

  /// Makes a ranking from its parts, keeping the order of every collection.
  ///
  /// @param knowledgeBaseFingerprint the [Fingerprint] of the knowledge base that was ranked
  /// @param strictAxioms T*: the strict axioms of the knowledge base, together with `C ⊑ D` for
  ///     each default `C ⊑~ D` of infinite rank
  /// @param ranks the defaults of each finite rank, from rank 0 up
  /// @param infiniteRank the defaults of infinite rank
  /// @throws NullPointerException if any argument or element is null
  /// @throws IllegalArgumentException if a rank is empty or a default appears more than once
  Ranking(
      String knowledgeBaseFingerprint,
      Collection<OWLAxiom> strictAxioms,
      List<? extends Collection<Default>> ranks,
      Collection<Default> infiniteRank) {
    this.knowledgeBaseFingerprint =
        Objects.requireNonNull(knowledgeBaseFingerprint, "knowledgeBaseFingerprint");
    this.strictAxioms = Ordered.copyOf(strictAxioms);
    this.ranks = ranks.stream().map(Ordered::copyOf).toList();
    this.infiniteRank = Ordered.copyOf(infiniteRank);
    Set<Default> seen = new HashSet<>();
    for (int i = 0; i < ranks.size(); i++) {
      if (this.ranks.get(i).isEmpty()) {
        throw new IllegalArgumentException("Rank " + i + " has no defaults");
      }
      requireNew(ranks.get(i), seen);
    }
    requireNew(infiniteRank, seen);
  }

  /// The strict axioms T*.
  ///
  /// @return the strict axioms of the knowledge base, together with `C ⊑ D` for each default
  ///     `C ⊑~ D` of infinite rank, in the order of the knowledge base
  public SequencedSet<OWLAxiom> strictAxioms() {
    return strictAxioms;
  }

  /// The defaults of each finite rank.
  ///
  /// @return the ranks, from rank 0 up; no rank is empty, and within a rank the defaults are in
  ///     the order of the knowledge base
  public List<SequencedSet<Default>> ranks() {
    return ranks;
  }

  /// The defaults of infinite rank, which no element of any model can satisfy as antecedents.
  ///
  /// @return the defaults, in the order of the knowledge base
  public SequencedSet<Default> infiniteRank() {
    return infiniteRank;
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
    for (SequencedSet<Default> rank : ranks.subList(Math.min(i, ranks.size()), ranks.size())) {
      result.addAll(rank);
    }
    return result;
  }

  /// Whether this is a ranking of the knowledge base: one computed for a knowledge base with the
  /// same strict axioms and defaults.
  boolean isFor(KnowledgeBase knowledgeBase) {
    return knowledgeBaseFingerprint.equals(Fingerprint.of(knowledgeBase));
  }

  /// The fingerprint of the knowledge base this ranking was computed for.
  String knowledgeBaseFingerprint() {
    return knowledgeBaseFingerprint;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Ranking that
        && knowledgeBaseFingerprint.equals(that.knowledgeBaseFingerprint)
        && strictAxioms.equals(that.strictAxioms)
        && ranks.equals(that.ranks)
        && infiniteRank.equals(that.infiniteRank);
  }

  @Override
  public int hashCode() {
    return Objects.hash(knowledgeBaseFingerprint, strictAxioms, ranks, infiniteRank);
  }

  /// The ranks and the defaults of infinite rank, for messages.
  @Override
  public String toString() {
    return "Ranking[ranks=" + ranks + ", infiniteRank=" + infiniteRank + "]";
  }

  private static void requireNew(Collection<Default> defaults, Set<Default> seen) {
    for (Default d : defaults) {
      if (!seen.add(d)) {
        throw new IllegalArgumentException("A default appears more than once: " + d);
      }
    }
  }
}
