package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.List;

/// The subsets of a given size of a list.
///
/// Stateless and safe to use from any thread.
final class Subsets {

  private Subsets() {}

  /// Every subset of `items` with exactly `size` elements, each in the order of `items`. The
  /// subsets come in lexicographic order of their positions in `items`. There is one subset, the
  /// empty one, when `size` is 0, and none when `size` is larger than the list.
  ///
  /// All subsets of the size are built at once. The lexicographic search asks for each size at
  /// most once per rank, and a rank with many defaults makes the search slow, because of the
  /// reasoner calls, long before these lists get large.
  ///
  /// @throws IllegalArgumentException if `size` is negative
  static <T> List<List<T>> ofSize(List<T> items, int size) {
    if (size < 0) {
      throw new IllegalArgumentException("A subset cannot have a negative size: " + size);
    }
    List<List<T>> result = new ArrayList<>();
    addSubsets(items, size, 0, new ArrayList<>(), result);
    return result;
  }

  /// Adds every way to complete `chosen` to `size` elements with items from `start` on.
  private static <T> void addSubsets(
      List<T> items, int size, int start, List<T> chosen, List<List<T>> result) {
    if (chosen.size() == size) {
      result.add(List.copyOf(chosen));
      return;
    }
    for (int i = start; i <= items.size() - (size - chosen.size()); i++) {
      chosen.add(items.get(i));
      addSubsets(items, size, i + 1, chosen, result);
      chosen.removeLast();
    }
  }
}
