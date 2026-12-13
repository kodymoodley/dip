package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// A knowledge base after ranking, with a classical checker loaded with the strict axioms T* of
/// the ranking. The closures are answered from here.
///
/// Classical answers that are expensive to get again are remembered, up to a fixed number each
/// (docs/algorithms.md, Section 8).
///
/// Holds a reasoner, so close it when it is no longer needed. Not thread-safe, because the
/// reasoner is not. Confine each instance to one thread.
final class RankedKnowledgeBase implements AutoCloseable {

  /// How many answers each cache holds. Questions about individuals ask the same classical
  /// questions many times, for different closures and orders of the individuals.
  private static final int CACHE_ANSWERS = 10_000;

  /// How many axioms or defaults the questions in each cache may hold in all. A question about
  /// consistency holds a copy of the assertions, so this keeps a large ABox from filling the
  /// memory with them.
  private static final long CACHE_SIZE = 1_000_000;

  private final Ranking ranking;
  private final EntailmentChecker strictChecker;
  private final boolean consistent;

  /// Whether a set of defaults fits a concept.
  private record FitsQuestion(Set<Default> defaults, OWLClassExpression concept) {}

  private final AnswerCache<FitsQuestion, Boolean> fitsAnswers =
      new AnswerCache<>(CACHE_ANSWERS, CACHE_SIZE, q -> q.defaults().size() + 1);
  private final AnswerCache<Set<OWLAxiom>, Boolean> consistencyAnswers =
      new AnswerCache<>(CACHE_ANSWERS, CACHE_SIZE, Set::size);

  /// Whether the reasoner answers questions about nominals (see [#isConsistentWith(Set,
  /// OWLNamedIndividual, OWLClassExpression)]).
  private final boolean nominals;

  /// A reasoner for T* and [#aboxAssertions], kept open while consecutive checks are about the
  /// same assertions, as they are while the extensions are worked out. Null when there is none.
  private @Nullable EntailmentChecker aboxChecker;

  private Set<OWLAxiom> aboxAssertions = Set.of();

  private RankedKnowledgeBase(
      Ranking ranking, EntailmentChecker strictChecker, boolean consistent, boolean nominals) {
    this.ranking = ranking;
    this.strictChecker = strictChecker;
    this.consistent = consistent;
    this.nominals = nominals;
  }

  /// Ranks the knowledge base with `ComputeRanking` (docs/algorithms.md, Section 4) and checks
  /// whether it is consistent (Section 5).
  ///
  /// The outer loop repeats: once the defaults of infinite rank are added to the strict axioms,
  /// further defaults can turn out to have infinite rank (TOCL Example 4, ISWC Example 2).
  ///
  /// @throws NullPointerException if an argument is null
  /// @throws ReasonerFailureException if the reasoner fails
  static RankedKnowledgeBase of(KnowledgeBase knowledgeBase, CheckedReasonerFactory factory) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(factory, "factory");
    Set<OWLAxiom> strictAxioms = new LinkedHashSet<>(knowledgeBase.strictAxioms());
    List<Default> remaining = List.copyOf(knowledgeBase.defaults());
    List<Default> infiniteRank = new ArrayList<>();
    EntailmentChecker checker = EntailmentChecker.of(factory, strictAxioms);
    // The checker is closed on every way out except a normal return, which hands it over. A
    // finally block, unlike a catch, also covers errors such as StackOverflowError.
    boolean handedOver = false;
    try {
      // Ends because each pass that does not return removes at least one default from
      // `remaining`: the totally exceptional ones, which are not empty then.
      while (true) {
        List<List<Default>> sequence = exceptionalitySequence(checker, remaining);
        List<Default> totallyExceptional = sequence.getLast();
        if (totallyExceptional.isEmpty()) {
          // The defaults of infinite rank are found pass by pass. Putting them in the order of
          // the knowledge base makes the ranking the same as one read back by SavedRanking.
          var ranking =
              new Ranking(
                  Fingerprint.of(knowledgeBase),
                  strictAxioms,
                  ranksOf(sequence),
                  Ordered.intersection(knowledgeBase.defaults(), infiniteRank));
          var ranked =
              new RankedKnowledgeBase(
                  ranking,
                  checker,
                  knowledgeBaseIsConsistent(checker, knowledgeBase.assertions()),
                  factory.supportsNominals());
          handedOver = true;
          return ranked;
        }
        infiniteRank.addAll(totallyExceptional);
        List<OWLAxiom> added =
            totallyExceptional.stream().<OWLAxiom>map(Default::asSubClassOf).toList();
        strictAxioms.addAll(added);
        // The new checker becomes current before the old one is closed, so that the finally
        // block closes the right one whichever step fails.
        EntailmentChecker previous = checker;
        checker = checker.with(added);
        previous.close();
        remaining = Ordered.without(remaining, totallyExceptional);
      }
    } finally {
      if (!handedOver) {
        checker.close();
      }
    }
  }

  /// A ranked knowledge base with a ranking computed before, for example a saved one, so that
  /// the knowledge base is not ranked again. Only checks whether it is consistent (Section 5).
  ///
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the ranking was computed for a different knowledge base
  /// @throws ReasonerFailureException if the reasoner fails
  static RankedKnowledgeBase of(
      KnowledgeBase knowledgeBase, Ranking ranking, CheckedReasonerFactory factory) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(ranking, "ranking");
    Objects.requireNonNull(factory, "factory");
    if (!ranking.isFor(knowledgeBase)) {
      throw new IllegalArgumentException("The ranking was computed for a different knowledge base");
    }
    EntailmentChecker checker = EntailmentChecker.of(factory, ranking.strictAxioms());
    boolean handedOver = false;
    try {
      var ranked =
          new RankedKnowledgeBase(
              ranking,
              checker,
              knowledgeBaseIsConsistent(checker, knowledgeBase.assertions()),
              factory.supportsNominals());
      handedOver = true;
      return ranked;
    } finally {
      if (!handedOver) {
        checker.close();
      }
    }
  }

  /// The ranking.
  Ranking ranking() {
    return ranking;
  }

  /// Whether the knowledge base is consistent: T* is consistent and, if there are assertions,
  /// so is T* together with them (docs/algorithms.md, Section 5).
  boolean isConsistent() {
    return consistent;
  }

  /// Whether a set of defaults fits a concept: the concept stays satisfiable with respect to T*
  /// when the materialisations of the defaults apply to it (docs/algorithms.md, Sections 3 and 7).
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean fits(Collection<Default> defaults, OWLClassExpression concept) {
    // The key is a hashed copy whose order changes from run to run, so the reasoner gets the
    // defaults in their own order instead.
    return fitsAnswers.answer(
        new FitsQuestion(Set.copyOf(defaults), concept),
        _ -> defaultsFit(strictChecker, defaults, concept));
  }

  /// The rank of a concept: the least i from 0 to n + 1 such that the defaults of rank i and
  /// higher fit it, or infinite when it is unsatisfiable with respect to T* (docs/algorithms.md,
  /// Section 4). The defaults of rank n + 1 and higher form the empty set, which fits every
  /// satisfiable concept.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  Rank rankOf(OWLClassExpression concept) {
    if (!isSatisfiable(concept)) {
      return new Rank.Infinite();
    }
    return new Rank.Finite(DefaultSelection.firstFittingRank(ranking, d -> fits(d, concept)));
  }

  /// Whether the concept is satisfiable with respect to T*, that is, whether its rank is finite.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean isSatisfiable(OWLClassExpression concept) {
    return strictChecker.isSatisfiable(Objects.requireNonNull(concept, "concept"));
  }

  /// Whether T* entails `sub ⊑ sup` (docs/algorithms.md, Section 6.1).
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entailsSubsumption(OWLClassExpression sub, OWLClassExpression sup) {
    return strictChecker.entails(sub, sup);
  }

  /// Whether T* entails `⊓S̄ ⊓ sub ⊑ sup`, where S is `defaults`: whether `sup` follows for a
  /// `sub` to which the defaults apply.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entailsWithDefaults(
      Collection<Default> defaults, OWLClassExpression sub, OWLClassExpression sup) {
    return strictChecker.entails(withDefaultsApplied(defaults, sub), sup);
  }

  /// Whether T* together with the axioms is consistent. Loads a new reasoner, unless the same
  /// question was asked before.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean isConsistentWith(Collection<? extends OWLAxiom> axioms) {
    return consistencyAnswers.answer(
        Set.copyOf(axioms), _ -> consistentTogether(strictChecker, axioms));
  }

  /// Whether T*, the assertions and `concept(individual)` are consistent together. Unless the
  /// same question was asked before, a reasoner that supports nominals answers it as whether
  /// `{individual} ⊓ concept` is satisfiable with respect to T* and the assertions, on a reasoner
  /// kept for those assertions (docs/algorithms.md, Section 8). Other reasoners load T*, the
  /// assertions and the new assertion each time.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean isConsistentWith(
      Set<OWLAxiom> assertions, OWLNamedIndividual individual, OWLClassExpression concept) {
    OWLClassExpression simple = Concepts.simplified(concept);
    Set<OWLAxiom> all = new LinkedHashSet<>(assertions);
    all.add(Concepts.factory().getOWLClassAssertionAxiom(simple, individual));
    if (!nominals) {
      return isConsistentWith(all);
    }
    return consistencyAnswers.answer(
        Set.copyOf(all),
        _ ->
            checkerFor(assertions)
                .isSatisfiable(
                    Concepts.and(
                        List.of(Concepts.factory().getOWLObjectOneOf(individual), simple))));
  }

  /// Whether T* together with the assertions entails `concept(individual)`, that is, whether
  /// adding `(¬concept)(individual)` makes them inconsistent.
  ///
  /// @throws ReasonerFailureException if the reasoner fails
  boolean entailsInstance(
      Set<OWLAxiom> assertions, OWLNamedIndividual individual, OWLClassExpression concept) {
    return !isConsistentWith(assertions, individual, Concepts.not(concept));
  }

  /// Disposes of the reasoners. This instance must not be used afterwards.
  @Override
  public void close() {
    try {
      closeAboxChecker();
    } finally {
      strictChecker.close();
    }
  }

  /// The reasoner for T* and the assertions: the one kept from the last call if it holds the
  /// same assertions, otherwise a new one, which replaces it.
  private EntailmentChecker checkerFor(Set<OWLAxiom> assertions) {
    EntailmentChecker current = aboxChecker;
    if (current != null && aboxAssertions.equals(assertions)) {
      return current;
    }
    closeAboxChecker();
    EntailmentChecker loaded = strictChecker.with(assertions);
    aboxChecker = loaded;
    aboxAssertions = Set.copyOf(assertions);
    return loaded;
  }

  private void closeAboxChecker() {
    EntailmentChecker current = aboxChecker;
    aboxChecker = null;
    aboxAssertions = Set.of();
    if (current != null) {
      current.close();
    }
  }

  private static boolean defaultsFit(
      EntailmentChecker checker, Collection<Default> defaults, OWLClassExpression concept) {
    return checker.isSatisfiable(withDefaultsApplied(defaults, concept));
  }

  /// `⊓S̄ ⊓ concept`: the concept with the materialisations of the defaults S applied to it.
  private static OWLClassExpression withDefaultsApplied(
      Collection<Default> defaults, OWLClassExpression concept) {
    return Concepts.and(List.of(Default.conjunctionOfMaterialisations(defaults), concept));
  }

  /// E₀ = `defaults`, Eᵢ₊₁ = the defaults in Eᵢ whose antecedent Eᵢ does not fit, up to and
  /// including the first Eₘ with Eₘ₊₁ = Eₘ (docs/algorithms.md, Sections 3 and 4).
  private static List<List<Default>> exceptionalitySequence(
      EntailmentChecker checker, List<Default> defaults) {
    List<List<Default>> sequence = new ArrayList<>();
    sequence.add(defaults);
    // Ends because each set added is a strict subset of the one before it.
    while (true) {
      List<Default> current = sequence.getLast();
      List<Default> exceptional =
          current.stream().filter(d -> !defaultsFit(checker, current, d.antecedent())).toList();
      if (exceptional.size() == current.size()) {
        return sequence;
      }
      sequence.add(exceptional);
    }
  }

  /// Dⱼ = Eⱼ \ Eⱼ₊₁ for each j below the last element of the sequence.
  private static List<List<Default>> ranksOf(List<List<Default>> sequence) {
    List<List<Default>> ranks = new ArrayList<>();
    for (int j = 0; j < sequence.size() - 1; j++) {
      ranks.add(Ordered.without(sequence.get(j), sequence.get(j + 1)));
    }
    return ranks;
  }

  /// Whether the knowledge base is consistent: T* is, and so is T* with the assertions
  /// (docs/algorithms.md, Section 5).
  private static boolean knowledgeBaseIsConsistent(
      EntailmentChecker strictChecker, Set<OWLAxiom> assertions) {
    return strictChecker.isConsistent()
        && (assertions.isEmpty() || consistentTogether(strictChecker, assertions));
  }

  /// Whether T*, which `strictChecker` holds, is consistent together with the axioms.
  private static boolean consistentTogether(
      EntailmentChecker strictChecker, Collection<? extends OWLAxiom> axioms) {
    try (var withAxioms = strictChecker.with(axioms)) {
      return withAxioms.isConsistent();
    }
  }
}
