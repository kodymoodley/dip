package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// The ABox extensions of a closure (docs/algorithms.md, Section 7). For each order of the
/// individuals named in the assertions, each individual in turn gets the defaults that the
/// closure chooses for it, given the assertions so far. Lexicographic closure can offer several
/// sets for one individual, and each one leads to its own extension.
///
/// Trying every order would repeat work: two orders that have handled the same individuals and
/// reached the same assertions lead to the same extensions from there on. So the extensions
/// reachable from each such state are worked out once and remembered.
///
/// Not thread-safe: it uses the reasoner of a [RankedKnowledgeBase] and keeps the states it has
/// reached. Use each instance for one computation.
final class Extensions {

  /// The individuals still to handle, in the order of their IRIs, and the assertions so far.
  private record State(List<OWLNamedIndividual> remaining, Set<OWLAxiom> assertions) {}

  private final Closure closure;
  private final RankedKnowledgeBase ranked;
  private final Map<State, Set<Set<OWLAxiom>>> reachable = new HashMap<>();

  private Extensions(Closure closure, RankedKnowledgeBase ranked) {
    this.closure = closure;
    this.ranked = ranked;
  }

  /// The distinct extensions of the assertions in the closure, each one the assertions together
  /// with what the defaults add.
  ///
  /// T* together with the assertions must be consistent.
  ///
  /// The single-extension shortcut is tried first unless `speedups` is [Speedups#OFF].
  ///
  /// @throws IllegalArgumentException for preferential closure, which has no procedure for
  ///     individuals
  /// @throws ReasonerFailureException if the reasoner fails
  static List<Set<OWLAxiom>> of(
      Closure closure, RankedKnowledgeBase ranked, Set<OWLAxiom> assertions, Speedups speedups) {
    if (speedups == Speedups.ON && singleExtensionPossible(closure)) {
      Optional<Set<OWLAxiom>> single = singleExtension(closure, ranked, assertions);
      if (single.isPresent()) {
        return List.of(single.orElseThrow());
      }
    }
    var start = new State(individualsOf(assertions), Ordered.copyOf(assertions));
    return List.copyOf(new Extensions(closure, ranked).reachableFrom(start));
  }

  /// Whether the single-extension shortcut holds for the closure (docs/algorithms.md, Section 7,
  /// "Single extension"; proof in docs/proofs.md, Section 3). It is not known to hold for
  /// relevant closure, where more assertions can create new justifications.
  private static boolean singleExtensionPossible(Closure closure) {
    return switch (closure) {
      case RATIONAL, LEXICOGRAPHIC -> true;
      case BASIC_RELEVANT, MINIMAL_RELEVANT -> false;
      case PREFERENTIAL ->
          throw new IllegalArgumentException(
              "Preferential closure has no procedure for individuals");
    };
  }

  /// The only extension, if the shortcut finds it: each individual gets the one set of defaults
  /// that the closure chooses for it against the assertions alone, and the result is consistent.
  /// Empty when an individual has more than one choice or the result is inconsistent; then
  /// every order must be tried.
  private static Optional<Set<OWLAxiom>> singleExtension(
      Closure closure, RankedKnowledgeBase ranked, Set<OWLAxiom> assertions) {
    Set<OWLAxiom> all = new LinkedHashSet<>(assertions);
    for (OWLNamedIndividual individual : individualsOf(assertions)) {
      List<Set<OWLAxiom>> choices = afterDefaultsGiven(closure, ranked, assertions, individual);
      if (choices.size() != 1) {
        return Optional.empty();
      }
      all.addAll(choices.getFirst());
    }
    return ranked.isConsistentWith(all) ? Optional.of(Ordered.copyOf(all)) : Optional.empty();
  }

  /// The individuals named in the assertions, in the order of their IRIs.
  static List<OWLNamedIndividual> individualsOf(Collection<OWLAxiom> assertions) {
    return assertions.stream()
        .flatMap(OWLAxiom::individualsInSignature)
        .distinct()
        .sorted(Comparator.comparing(OWLNamedIndividual::getIRI))
        .toList();
  }

  /// The assertions after the individual gets the defaults that the closure chooses for it: one
  /// result for rational and relevant closure, and one for each basis for lexicographic closure.
  ///
  /// T* together with the assertions must be consistent.
  ///
  /// @throws IllegalArgumentException for preferential closure
  /// @throws ReasonerFailureException if the reasoner fails
  static List<Set<OWLAxiom>> afterDefaultsGiven(
      Closure closure,
      RankedKnowledgeBase ranked,
      Set<OWLAxiom> assertions,
      OWLNamedIndividual individual) {
    // A set of defaults fits the individual when T*, the assertions so far and the assertion
    // that the individual satisfies their materialisations are consistent together.
    Predicate<Collection<Default>> fits =
        defaults ->
            ranked.isConsistentWith(
                assertions, individual, Default.conjunctionOfMaterialisations(defaults));
    List<Set<OWLAxiom>> results = new ArrayList<>();
    for (List<Default> chosen : DefaultSelection.choices(closure, ranked.ranking(), fits)) {
      results.add(withDefaultsApplied(assertions, chosen, individual));
    }
    return results;
  }

  private Set<Set<OWLAxiom>> reachableFrom(State state) {
    // Not computeIfAbsent: this method calls itself, and a HashMap must not be changed while
    // computeIfAbsent runs.
    Set<Set<OWLAxiom>> known = reachable.get(state);
    if (known != null) {
      return known;
    }
    Set<Set<OWLAxiom>> found = new LinkedHashSet<>();
    if (state.remaining().isEmpty()) {
      found.add(state.assertions());
    }
    for (OWLNamedIndividual next : state.remaining()) {
      List<OWLNamedIndividual> rest = Ordered.without(state.remaining(), List.of(next));
      for (Set<OWLAxiom> after : afterDefaultsGiven(closure, ranked, state.assertions(), next)) {
        found.addAll(reachableFrom(new State(rest, after)));
      }
    }
    reachable.put(state, found);
    return found;
  }

  /// The assertions together with `(⊓S̄)(individual)`, where S is `defaults`. Nothing is added
  /// for no defaults, so that the extensions stay the same as sets of assertions.
  private static Set<OWLAxiom> withDefaultsApplied(
      Set<OWLAxiom> assertions, Collection<Default> defaults, OWLNamedIndividual individual) {
    if (defaults.isEmpty()) {
      return assertions;
    }
    Set<OWLAxiom> result = new LinkedHashSet<>(assertions);
    result.add(
        Concepts.factory()
            .getOWLClassAssertionAxiom(
                Concepts.simplified(Default.conjunctionOfMaterialisations(defaults)), individual));
    return Ordered.copyOf(result);
  }
}
