package io.github.kodymoodley.dip;

import java.util.LinkedHashMap;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/// Remembers answers to questions that are expensive to ask again, such as classical checks
/// against one fixed set of axioms. It holds at most a fixed number of answers, and questions of
/// at most a fixed total size, and forgets the answers used longest ago to make room. The size
/// limit matters because a question can hold a copy of many axioms.
///
/// Not thread-safe. Confine each instance to one thread, like the reasoner whose answers it holds.
final class AnswerCache<Q, A> {

  /// The answers, with the one used longest ago first.
  private final LinkedHashMap<Q, A> answers = new LinkedHashMap<>(16, 0.75f, true);

  private final int maxAnswers;
  private final long maxSize;
  private final ToIntFunction<Q> sizeOf;
  private long size;

  /// A cache that holds at most `maxAnswers` answers to questions whose sizes, as `sizeOf`
  /// measures them, add up to at most `maxSize`. An answer to a question larger than that is
  /// not kept, and the other answers stay.
  ///
  /// @throws IllegalArgumentException if `maxAnswers` or `maxSize` is not positive
  AnswerCache(int maxAnswers, long maxSize, ToIntFunction<Q> sizeOf) {
    if (maxAnswers <= 0 || maxSize <= 0) {
      throw new IllegalArgumentException(
          "A cache must hold at least one answer: " + maxAnswers + " answers, size " + maxSize);
    }
    this.maxAnswers = maxAnswers;
    this.maxSize = maxSize;
    this.sizeOf = sizeOf;
  }

  /// The remembered answer to the question, or the answer `ask` gives, which is then remembered.
  /// `ask` must not use this cache.
  A answer(Q question, Function<Q, A> ask) {
    A known = answers.get(question);
    if (known != null) {
      return known;
    }
    A answer = ask.apply(question);
    int questionSize = sizeOf.applyAsInt(question);
    if (questionSize > maxSize) {
      // Keeping it would mean forgetting every other answer first, and then this one too.
      return answer;
    }
    answers.put(question, answer);
    size += questionSize;
    while (!answers.isEmpty() && (answers.size() > maxAnswers || size > maxSize)) {
      var eldest = answers.pollFirstEntry();
      size -= sizeOf.applyAsInt(eldest.getKey());
    }
    return answer;
  }
}
