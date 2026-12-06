package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLAxiom;

class RankingTest {

  private static final Default AB = new Default(cls("A"), cls("B"));
  private static final Default BC = new Default(cls("B"), cls("C"));
  private static final Default CD = new Default(cls("C"), cls("D"));

  @Test
  void theHighestRankIsTheLastIndex() {
    var ranking = new Ranking(Set.of(), List.of(List.of(AB), List.of(BC)), List.of());
    assertThat(ranking.highestRank()).isEqualTo(1);
  }

  @Test
  void withNoRanksTheHighestRankIsMinusOne() {
    assertThat(new Ranking(Set.of(), List.of(), List.of()).highestRank()).isEqualTo(-1);
  }

  @Test
  void fromRankGivesThatRankAndEveryHigherOne() {
    var ranking = new Ranking(Set.of(), List.of(List.of(AB), List.of(BC), List.of(CD)), List.of());
    assertThat(ranking.fromRank(0)).containsExactly(AB, BC, CD);
    assertThat(ranking.fromRank(1)).containsExactly(BC, CD);
  }

  @Test
  void fromRankAboveTheHighestRankIsEmpty() {
    var ranking = new Ranking(Set.of(), List.of(List.of(AB)), List.of());
    assertThat(ranking.fromRank(1)).isEmpty();
  }

  @Test
  void fromANegativeRankIsRejected() {
    var ranking = new Ranking(Set.of(), List.of(List.of(AB)), List.of());
    assertThatIllegalArgumentException().isThrownBy(() -> ranking.fromRank(-1));
  }

  @Test
  void anEmptyRankIsRejected() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Ranking(Set.of(), List.of(List.of(AB), List.of()), List.of()));
  }

  @Test
  void aDefaultInTwoRanksIsRejected() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Ranking(Set.of(), List.of(List.of(AB), List.of(AB)), List.of()));
  }

  @Test
  void aDefaultWithBothAFiniteAndTheInfiniteRankIsRejected() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new Ranking(Set.of(), List.of(List.of(AB)), List.of(AB)));
  }

  @Test
  void theOrderOfTheStrictAxiomsIsKept() {
    var given =
        new LinkedHashSet<OWLAxiom>(List.of(sub(cls("C"), cls("A")), sub(cls("A"), cls("B"))));
    assertThat(new Ranking(given, List.of(), List.of()).strictAxioms())
        .containsExactly(sub(cls("C"), cls("A")), sub(cls("A"), cls("B")));
  }
}
