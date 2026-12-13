package io.github.kodymoodley.dip.benchmarks;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kodymoodley.dip.benchmarks.LoadCounts.Count;
import java.util.List;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;

class LoadCountsTest {

  /// The counts measured on 2026-12-13. The counts are exact, so a change that makes DIP load
  /// more reasoners or ask more checks fails this test. When a change lowers a count on purpose,
  /// lower its limit here too, so that the saving is kept.
  private static final List<Count> LIMITS =
      List.of(
          new Count("rank, 10 kinds", 4, 115),
          new Count("rank, 30 kinds", 4, 935),
          new Count("concept question, 10 kinds, PREFERENTIAL", 5, 240),
          new Count("concept question, 10 kinds, RATIONAL", 4, 120),
          new Count("concept question, 10 kinds, BASIC_RELEVANT", 4, 543),
          new Count("concept question, 10 kinds, MINIMAL_RELEVANT", 4, 543),
          new Count("concept question, 10 kinds, LEXICOGRAPHIC", 4, 137),
          new Count("individual, 4 unlinked, RATIONAL", 7, 14),
          new Count("individual, 4 unlinked, LEXICOGRAPHIC", 7, 18),
          new Count("individual, 8 unlinked, RATIONAL", 7, 14),
          new Count("individual, 8 unlinked, LEXICOGRAPHIC", 7, 18),
          new Count("individual, 4 linked, RATIONAL", 8, 20),
          new Count("individual, 4 linked, LEXICOGRAPHIC", 37, 249),
          new Count("individual, 8 linked, RATIONAL", 8, 28),
          new Count("individual, 8 linked, LEXICOGRAPHIC", 877, 11167));

  @Test
  void noScenarioLoadsMoreReasonersOrAsksMoreChecksThanItsLimit() {
    List<Count> counts = LoadCounts.all();
    assertThat(counts)
        .extracting(Count::scenario)
        .containsExactlyElementsOf(LIMITS.stream().map(Count::scenario).toList());
    var softly = new SoftAssertions();
    for (int i = 0; i < counts.size(); i++) {
      Count count = counts.get(i);
      Count limit = LIMITS.get(i);
      softly
          .assertThat(count.loads())
          .as("loads, %s", count.scenario())
          .isLessThanOrEqualTo(limit.loads());
      softly
          .assertThat(count.checks())
          .as("checks, %s", count.scenario())
          .isLessThanOrEqualTo(limit.checks());
    }
    softly.assertAll();
  }
}
