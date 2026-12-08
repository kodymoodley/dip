package io.github.kodymoodley.dip;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/// Remembers answers to questions that are expensive to ask again, such as classical checks
/// against one fixed set of axioms. It holds at most a fixed number of answers and forgets the
/// one used longest ago to make room.
///
/// Not thread-safe. Confine each instance to one thread, like the reasoner whose answers it holds.
final class AnswerCache<Q, A> {

  private final Map<Q, A> answers;

  /// A cache that holds at most `size` answers.
  ///
  /// @throws IllegalArgumentException if `size` is not positive
  AnswerCache(int size) {
    if (size <= 0) {
      throw new IllegalArgumentException("A cache must hold at least one answer: " + size);
    }
    // Access order, so that the eldest entry is the one used longest ago.
    answers =
        new LinkedHashMap<>(16, 0.75f, true) {
          @Override
          protected boolean removeEldestEntry(Map.Entry<Q, A> eldest) {
            return size() > size;
          }
        };
  }

  /// The remembered answer to the question, or the answer `ask` gives, which is then remembered.
  /// `ask` must not use this cache.
  A answer(Q question, Function<Q, A> ask) {
    A known = answers.get(question);
    if (known != null) {
      return known;
    }
    A answer = ask.apply(question);
    answers.put(question, answer);
    return answer;
  }
}
