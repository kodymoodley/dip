package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.api.Test;

class SubsetsTest {

  @Test
  void subsetsOfSizeTwoInOrder() {
    assertThat(Subsets.ofSize(List.of("a", "b", "c"), 2))
        .containsExactly(List.of("a", "b"), List.of("a", "c"), List.of("b", "c"));
  }

  @Test
  void theOnlySubsetOfSizeZeroIsEmpty() {
    assertThat(Subsets.ofSize(List.of("a", "b"), 0)).containsExactly(List.of());
  }

  @Test
  void thereIsNoSubsetLargerThanTheList() {
    assertThat(Subsets.ofSize(List.of("a"), 2)).isEmpty();
  }

  @Test
  void aNegativeSizeIsRejected() {
    assertThatIllegalArgumentException().isThrownBy(() -> Subsets.ofSize(List.of("a"), -1));
  }
}
