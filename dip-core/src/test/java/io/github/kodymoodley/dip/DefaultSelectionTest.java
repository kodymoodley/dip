package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.defaultNamed;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/// Tests the choice of defaults with a fits test given by conflict sets, so that each rule of
/// docs/algorithms.md, Sections 6.4 to 6.6, is checked without a reasoner.
class DefaultSelectionTest {

  private static final Default A = defaultNamed("a");
  private static final Default B = defaultNamed("b");
  private static final Default C = defaultNamed("c");
  private static final Default D = defaultNamed("d");
  private static final Default E = defaultNamed("e");

  @Nested
  class Rational {

    private final Ranking ranking =
        new Ranking("test", Set.of(), List.of(List.of(A, B), List.of(C), List.of(D)), List.of());

    @Test
    void whenEverythingFitsAllDefaultsApply() {
      assertThat(DefaultSelection.rational(ranking, ConflictSets.of())).containsExactly(A, B, C, D);
    }

    @Test
    void aConflictWithRankZeroDropsAllOfRankZero() {
      assertThat(DefaultSelection.rational(ranking, ConflictSets.of(Set.of(A, C))))
          .containsExactly(C, D);
    }

    @Test
    void whenNoRankFitsNoDefaultApplies() {
      var fits = ConflictSets.of(Set.of(D));
      assertThat(DefaultSelection.firstFittingRank(ranking, fits)).isEqualTo(3);
      assertThat(DefaultSelection.rational(ranking, fits)).isEmpty();
    }
  }

  @Nested
  class Lexicographic {

    @Test
    void moreDefaultsBeatFewerWithinARank() {
      // B conflicts with both A and C, so {A, C} is larger than {B}.
      var ranking = new Ranking("test", Set.of(), List.of(List.of(A, B, C)), List.of());
      var fits = ConflictSets.of(Set.of(A, B), Set.of(B, C));
      assertThat(DefaultSelection.lexicographicBases(ranking, fits)).containsExactly(List.of(A, C));
    }

    @Test
    void aHigherRankCountsBeforeAnyNumberOfLowerOnes() {
      // D on rank 1 conflicts with A, B and C on rank 0; keeping D wins although it costs three.
      var ranking = new Ranking("test", Set.of(), List.of(List.of(A, B, C), List.of(D)), List.of());
      var fits = ConflictSets.of(Set.of(A, D), Set.of(B, D), Set.of(C, D));
      assertThat(DefaultSelection.lexicographicBases(ranking, fits)).containsExactly(List.of(D));
    }

    @Test
    void aTieAtAHigherRankIsDecidedByTheLowerRanks() {
      // On rank 1, {C} and {D} tie. Only {C} leaves room for both A and B on rank 0.
      var ranking = new Ranking("test", Set.of(), List.of(List.of(A, B), List.of(C, D)), List.of());
      var fits = ConflictSets.of(Set.of(C, D), Set.of(D, A));
      assertThat(DefaultSelection.lexicographicBases(ranking, fits))
          .containsExactly(List.of(C, A, B));
    }

    @Test
    void tiesThatSurviveToRankZeroGiveSeveralBases() {
      var ranking = new Ranking("test", Set.of(), List.of(List.of(A, B)), List.of());
      var fits = ConflictSets.of(Set.of(A, B));
      assertThat(DefaultSelection.lexicographicBases(ranking, fits))
          .containsExactlyInAnyOrder(List.of(A), List.of(B));
    }

    @Test
    void withNoDefaultsTheOnlyBasisIsEmpty() {
      var ranking = new Ranking("test", Set.of(), List.of(), List.of());
      assertThat(DefaultSelection.lexicographicBases(ranking, ConflictSets.of()))
          .containsExactly(List.of());
    }
  }

  @Nested
  class Relevant {

    /// Two justifications: {A, C} with lowest rank 0 and {D, E} with lowest rank 1.
    private final Ranking ranking =
        new Ranking("test", Set.of(), List.of(List.of(A, B), List.of(C, D), List.of(E)), List.of());

    private final ConflictSets fits = ConflictSets.of(Set.of(A, C), Set.of(D, E));

    @Test
    void basicRelevantClosureRemovesRelevantDefaultsRankByRankUntilEveryConflictHasLostOne() {
      // Rank 0 loses A; {D, E} has not yet lost a default, so rank 1 loses C and D.
      assertThat(DefaultSelection.basicRelevant(ranking, fits)).containsExactly(B, E);
    }

    @Test
    void minimalRelevantClosureRemovesOnlyTheLowestRankedPartOfEachJustification() {
      // Only A (lowest part of {A, C}) and D (lowest part of {D, E}) go, so C stays.
      assertThat(DefaultSelection.minimalRelevant(ranking, fits)).containsExactly(B, C, E);
    }

    @Test
    void basicRelevantClosureStopsOnceEveryJustificationHasLostADefault() {
      // Once A on rank 0 is removed, {A, C} has lost a default, so C on rank 1 is kept
      // (docs/algorithms.md,
      // Section 6.6: basic relevant closure does not always remove every relevant default).
      assertThat(DefaultSelection.basicRelevant(ranking, ConflictSets.of(Set.of(A, C))))
          .containsExactly(B, C, D, E);
    }

    @Test
    void withNoConflictEveryDefaultIsKept() {
      assertThat(DefaultSelection.minimalRelevant(ranking, ConflictSets.of()))
          .containsExactly(A, B, C, D, E);
    }
  }

  /// The defaults of rank i + 1 and higher are a subset of those of rank i and higher, so the
  /// first rank that fits can be found by binary search.
  @Test
  void theFirstFittingRankIsFoundWithFewQuestions() {
    List<List<Default>> ranks = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      ranks.add(List.of(defaultNamed("d" + i)));
    }
    var ranking = new Ranking("test", Set.of(), ranks, List.of());
    List<Integer> asked = new ArrayList<>();
    int first =
        DefaultSelection.firstFittingRank(
            ranking,
            defaults -> {
              asked.add(defaults.size());
              return defaults.size() <= 3;
            });
    assertThat(first).isEqualTo(5);
    assertThat(asked).hasSizeLessThanOrEqualTo(4);
  }
}
