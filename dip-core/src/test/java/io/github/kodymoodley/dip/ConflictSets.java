package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/// A fits test for tests that need no reasoner: a set of defaults fits unless it contains one of
/// the given conflict sets. Like the real test, it is monotonic: every subset of a fitting set
/// fits.
///
/// @param conflicts the sets of defaults that do not fit together
record ConflictSets(List<Set<Default>> conflicts) implements Predicate<Collection<Default>> {

  ConflictSets {
    conflicts = conflicts.stream().map(Set::copyOf).toList();
  }

  @SafeVarargs
  static ConflictSets of(Set<Default>... conflicts) {
    List<Set<Default>> list = new ArrayList<>();
    for (Set<Default> conflict : conflicts) {
      list.add(conflict);
    }
    return new ConflictSets(list);
  }

  @Override
  public boolean test(Collection<Default> defaults) {
    return conflicts.stream().noneMatch(defaults::containsAll);
  }
}
