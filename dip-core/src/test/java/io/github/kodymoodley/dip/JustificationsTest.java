package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.defaultNamed;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;

class JustificationsTest {

  private static final Default A = defaultNamed("a");
  private static final Default B = defaultNamed("b");
  private static final Default C = defaultNamed("c");
  private static final Default D = defaultNamed("d");
  private static final List<Default> ALL = List.of(A, B, C, D);

  @Test
  void defaultsThatFitHaveNoJustification() {
    assertThat(Justifications.all(ALL, ConflictSets.of())).isEmpty();
  }

  @Test
  void oneConflictIsTheOnlyJustification() {
    assertThat(Justifications.all(ALL, ConflictSets.of(Set.of(A, C))))
        .containsExactly(Set.of(A, C));
  }

  @Test
  void overlappingConflictsAreAllFound() {
    assertThat(Justifications.all(ALL, ConflictSets.of(Set.of(A, B), Set.of(B, C), Set.of(D))))
        .containsExactlyInAnyOrder(Set.of(A, B), Set.of(B, C), Set.of(D));
  }

  @Test
  void aConflictThatContainsAnotherIsNotAJustification() {
    assertThat(Justifications.all(ALL, ConflictSets.of(Set.of(A, B), Set.of(A))))
        .containsExactly(Set.of(A));
  }

  @Test
  void whenTheEmptySetDoesNotFitItIsTheOnlyJustification() {
    assertThat(Justifications.all(ALL, ConflictSets.of(Set.of(), Set.of(A))))
        .containsExactly(Set.of());
  }

  /// Compares the hitting-set search with trying every subset, on random conflict sets.
  @RepeatedTest(50)
  void theSearchFindsExactlyTheMinimalSetsThatDoNotFit(RepetitionInfo repetition) {
    var random = new Random(repetition.getCurrentRepetition());
    List<Default> defaults = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      defaults.add(defaultNamed("d" + i));
    }
    List<Set<Default>> conflicts = new ArrayList<>();
    for (int c = random.nextInt(5); c > 0; c--) {
      Set<Default> conflict = new HashSet<>();
      for (Default d : defaults) {
        if (random.nextInt(3) == 0) {
          conflict.add(d);
        }
      }
      if (!conflict.isEmpty()) {
        conflicts.add(conflict);
      }
    }
    var fits = new ConflictSets(conflicts);
    assertThat(Justifications.all(defaults, fits))
        .containsExactlyInAnyOrderElementsOf(minimalSetsThatDoNotFit(defaults, fits));
  }

  private static List<Set<Default>> minimalSetsThatDoNotFit(
      List<Default> defaults, ConflictSets fits) {
    List<Set<Default>> result = new ArrayList<>();
    for (int size = 0; size <= defaults.size(); size++) {
      for (List<Default> subset : Subsets.ofSize(defaults, size)) {
        Set<Default> candidate = Set.copyOf(subset);
        if (!fits.test(candidate) && result.stream().noneMatch(candidate::containsAll)) {
          result.add(candidate);
        }
      }
    }
    return result;
  }
}
