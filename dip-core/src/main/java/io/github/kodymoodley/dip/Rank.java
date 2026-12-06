package io.github.kodymoodley.dip;

/// The rank of a concept: a number from 0 to n + 1, where n is the highest rank of a default, or
/// infinite when the concept is unsatisfiable (docs/algorithms.md, Section 4).
///
/// A lower rank means more typical. Instances are immutable and safe to share between threads.
public sealed interface Rank {

  /// A finite rank.
  ///
  /// @param value the rank, 0 or more
  record Finite(int value) implements Rank {

    /// Makes a finite rank.
    ///
    /// @throws IllegalArgumentException if `value` is negative
    public Finite {
      if (value < 0) {
        throw new IllegalArgumentException("A rank cannot be negative: " + value);
      }
    }
  }

  /// The rank of an unsatisfiable concept.
  record Infinite() implements Rank {}
}
