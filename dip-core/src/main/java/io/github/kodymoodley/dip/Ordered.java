package io.github.kodymoodley.dip;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.SequencedCollection;
import java.util.SequencedSet;
import java.util.Set;

/// Copies of collections that keep the order of their elements, so that every run gives the
/// reasoner its input, and the user its output, in the same order.
///
/// Stateless and safe to use from any thread.
final class Ordered {

  private Ordered() {}

  /// An unmodifiable set with the elements of `elements` in their order, each once.
  ///
  /// @throws NullPointerException if an element is null
  static <T> SequencedSet<T> copyOf(Collection<? extends T> elements) {
    LinkedHashSet<T> copy = new LinkedHashSet<>();
    for (T element : elements) {
      copy.add(Objects.requireNonNull(element, "element"));
    }
    return Collections.unmodifiableSequencedSet(copy);
  }

  /// The elements of `all` that are not in `removed`, in the order of `all`.
  static <T> List<T> without(List<T> all, Collection<?> removed) {
    Set<?> toRemove = new HashSet<>(removed);
    return all.stream().filter(element -> !toRemove.contains(element)).toList();
  }

  /// The elements of `all` that are also in `other`, in the order of `all`.
  static <T> List<T> intersection(SequencedCollection<T> all, Collection<?> other) {
    Set<?> toKeep = new HashSet<>(other);
    return all.stream().filter(toKeep::contains).toList();
  }
}
