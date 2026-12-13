package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

/// The subsets of a given size of a list.
///
/// Stateless and safe to use from any thread.
final class Subsets {

  private Subsets() {}

  /// Every subset of `items` with exactly `size` elements, each in the order of `items`. The
  /// subsets come in lexicographic order of their positions in `items`. There is one subset, the
  /// empty one, when `size` is 0, and none when `size` is larger than the list.
  ///
  /// The subsets are made one at a time, as they are asked for, so that a rank with many
  /// defaults does not fill the memory with all its subsets at once (code review 5, DIP-27).
  ///
  /// @throws IllegalArgumentException if `size` is negative
  static <T> Iterable<List<T>> ofSize(List<T> items, int size) {
    if (size < 0) {
      throw new IllegalArgumentException("A subset cannot have a negative size: " + size);
    }
    List<T> copy = List.copyOf(items);
    return () -> new SubsetIterator<>(copy, size);
  }

  /// Walks through the subsets by their positions in the list: `positions` holds the positions
  /// of the next subset, in increasing order.
  private static final class SubsetIterator<T> implements Iterator<List<T>> {

    private final List<T> items;
    private final int[] positions;
    private boolean done;

    SubsetIterator(List<T> items, int size) {
      this.items = items;
      this.positions = new int[size];
      for (int i = 0; i < size; i++) {
        positions[i] = i;
      }
      this.done = size > items.size();
    }

    @Override
    public boolean hasNext() {
      return !done;
    }

    @Override
    public List<T> next() {
      if (done) {
        throw new NoSuchElementException();
      }
      List<T> subset = new ArrayList<>(positions.length);
      for (int position : positions) {
        subset.add(items.get(position));
      }
      advance();
      return List.copyOf(subset);
    }

    /// Moves to the next subset: the last position that can still move right moves one step,
    /// and the positions after it follow it closely.
    private void advance() {
      int size = positions.length;
      int i = size - 1;
      while (i >= 0 && positions[i] == items.size() - size + i) {
        i--;
      }
      if (i < 0) {
        done = true;
        return;
      }
      positions[i]++;
      for (int j = i + 1; j < size; j++) {
        positions[j] = positions[j - 1] + 1;
      }
    }
  }
}
