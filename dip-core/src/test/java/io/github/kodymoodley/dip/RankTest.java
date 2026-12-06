package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class RankTest {

  @Test
  void zeroIsARank() {
    assertThat(new Rank.Finite(0).value()).isZero();
  }

  @Test
  void aNegativeRankIsRejected() {
    assertThatIllegalArgumentException().isThrownBy(() -> new Rank.Finite(-1));
  }

  @Test
  void infiniteRanksAreEqual() {
    assertThat(new Rank.Infinite()).isEqualTo(new Rank.Infinite());
  }
}
