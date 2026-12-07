package io.github.kodymoodley.dip;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;

/// Finds the justifications of a conflict: the minimal sets of defaults that do not fit the
/// subject (RelC Definition 3 and Corollary 1; docs/algorithms.md, Section 6.6).
///
/// Only the fits test is used, so the justifications follow the local check of
/// docs/algorithms.md, Section 3, and any classical reasoner can be used. The test must be
/// monotonic: if a set of defaults fits, so does every subset of it.
///
/// The search is Reiter's hitting-set tree. Each node removes a set H of defaults. If the rest
/// fits, the node is a leaf. Otherwise the node takes a justification J of the rest, reusing a
/// known one that has no default in H when there is one, and has a child for each default in J.
/// A new justification is found by taking the defaults of the rest out one at a time and leaving
/// out each one without which the set still does not fit.
///
/// Stateless and safe to use from any thread, if the fits test is.
final class Justifications {

  private Justifications() {}

  /// Every justification in `defaults`: every set J ⊆ `defaults` that does not fit, such that
  /// every proper subset of J fits. Empty when `defaults` fits. The empty set is the only
  /// justification when the empty set does not fit. The justifications come in the order they
  /// are found, which is the same on every run.
  static List<Set<Default>> all(List<Default> defaults, Predicate<Collection<Default>> fits) {
    List<Set<Default>> found = new ArrayList<>();
    List<Set<Default>> leaves = new ArrayList<>();
    Set<Set<Default>> visited = new HashSet<>();
    Queue<Set<Default>> queue = new ArrayDeque<>();
    queue.add(Set.of());
    while (!queue.isEmpty()) {
      Set<Default> removed = queue.remove();
      if (!visited.add(removed) || leaves.stream().anyMatch(removed::containsAll)) {
        // A superset of a leaf removes more, and what is left of a fitting set still fits.
        continue;
      }
      List<Default> rest = Ordered.without(defaults, removed);
      if (fits.test(rest)) {
        leaves.add(removed);
        continue;
      }
      Optional<Set<Default>> known =
          found.stream().filter(j -> j.stream().noneMatch(removed::contains)).findFirst();
      Set<Default> justification;
      if (known.isPresent()) {
        justification = known.orElseThrow();
      } else {
        justification = oneJustification(rest, fits);
        found.add(justification);
      }
      for (Default d : justification) {
        Set<Default> child = new HashSet<>(removed);
        child.add(d);
        queue.add(Set.copyOf(child));
      }
    }
    return List.copyOf(found);
  }

  /// One justification inside `defaults`, which must not fit. Each default is taken out in turn
  /// and stays out if the set still does not fit without it.
  private static Set<Default> oneJustification(
      List<Default> defaults, Predicate<Collection<Default>> fits) {
    Set<Default> kept = new LinkedHashSet<>(defaults);
    for (Default d : defaults) {
      kept.remove(d);
      if (fits.test(kept)) {
        kept.add(d);
      }
    }
    return Ordered.copyOf(kept);
  }
}
