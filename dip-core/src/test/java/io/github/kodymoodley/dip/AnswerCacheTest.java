package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnswerCacheTest {

  @Test
  void aQuestionAskedTwiceIsAnsweredOnce() {
    var cache = new AnswerCache<String, Integer>(10);
    List<String> asked = new ArrayList<>();
    cache.answer("q", q -> ask(asked, q));
    assertThat(cache.answer("q", q -> ask(asked, q))).isEqualTo(1);
    assertThat(asked).containsExactly("q");
  }

  @Test
  void whenFullTheAnswerUsedLongestAgoIsForgotten() {
    var cache = new AnswerCache<String, Integer>(2);
    List<String> asked = new ArrayList<>();
    cache.answer("a", q -> ask(asked, q));
    cache.answer("b", q -> ask(asked, q));
    cache.answer("a", q -> ask(asked, q));
    cache.answer("c", q -> ask(asked, q));
    cache.answer("a", q -> ask(asked, q));
    cache.answer("b", q -> ask(asked, q));
    assertThat(asked).containsExactly("a", "b", "c", "b");
  }

  @Test
  void aCacheMustHoldAtLeastOneAnswer() {
    assertThatIllegalArgumentException().isThrownBy(() -> new AnswerCache<String, Integer>(0));
  }

  private static int ask(List<String> asked, String question) {
    asked.add(question);
    return question.length();
  }
}
