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

  @Test
  void aRankingMatchesTheKnowledgeBaseItWasComputedFor() {
    var kb = new KnowledgeBase(Set.of(sub(cls("A"), cls("B"))), List.of(AB, BC, CD), Set.of());
    var ranking =
        new Ranking(
            Set.of(sub(cls("A"), cls("B")), CD.asSubClassOf()),
            List.of(List.of(AB, BC)),
            List.of(CD));
    assertThat(ranking.matches(kb)).isTrue();
  }

  @Test
  void aRankingWithOtherDefaultsDoesNotMatch() {
    var kb = new KnowledgeBase(Set.of(), List.of(AB, BC), Set.of());
    assertThat(new Ranking(Set.of(), List.of(List.of(AB)), List.of()).matches(kb)).isFalse();
  }

  @Test
  void aRankingWithOtherStrictAxiomsDoesNotMatch() {
    var kb = new KnowledgeBase(Set.of(sub(cls("A"), cls("B"))), List.of(BC), Set.of());
    assertThat(new Ranking(Set.of(), List.of(List.of(BC)), List.of()).matches(kb)).isFalse();
  }

  @Test
  void aRankingWithoutTheStrictFormOfAnInfiniteDefaultDoesNotMatch() {
    var kb = new KnowledgeBase(Set.of(), List.of(AB), Set.of());
    assertThat(new Ranking(Set.of(), List.of(), List.of(AB)).matches(kb)).isFalse();
  }
}
