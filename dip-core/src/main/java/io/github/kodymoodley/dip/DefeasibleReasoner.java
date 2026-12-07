package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/// Answers defeasible questions about a knowledge base: the ranking of its defaults, the rank of
/// a concept, and whether a strict subsumption `C ⊑ D` or a default `C ⊑~ D` follows in each
/// closure (docs/algorithms.md, Sections 4 to 6).
///
/// Every answer is reduced to classical checks, made by an OWL reasoner. HermiT is used unless
/// another reasoner is given. Any reasoner that is sound and complete for the ontology's
/// language and at least ALC can be used (docs/algorithms.md, Section 9).
///
/// The knowledge base is ranked when the reasoner is made. An inconsistent knowledge base would
/// make every question hold, so questions about one throw instead; call [#isConsistent] first.
///
/// Each instance holds an OWL reasoner, so close it when it is no longer needed. Not
/// thread-safe, because OWL reasoners in general are not. Confine each instance to one thread.
public final class DefeasibleReasoner implements AutoCloseable {

  private final KnowledgeBase knowledgeBase;
  private final CheckedReasonerFactory factory;
  private final RankedKnowledgeBase ranked;

  private DefeasibleReasoner(KnowledgeBase knowledgeBase, CheckedReasonerFactory factory) {
    this.knowledgeBase = knowledgeBase;
    this.factory = factory;
    this.ranked = RankedKnowledgeBase.of(knowledgeBase, factory);
  }

  /// A reasoner for the knowledge base that uses HermiT for classical checks.
  ///
  /// @param knowledgeBase the knowledge base, for example from [KnowledgeBase#from]
  /// @return the reasoner, with the knowledge base ranked
  /// @throws NullPointerException if `knowledgeBase` is null
  /// @throws ReasonerFailureException if HermiT fails on the knowledge base
  public static DefeasibleReasoner of(KnowledgeBase knowledgeBase) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    return new DefeasibleReasoner(knowledgeBase, CheckedReasonerFactory.hermit());
  }

  /// A reasoner for the knowledge base that uses the given OWL reasoner for classical checks.
  ///
  /// @param knowledgeBase the knowledge base, for example from [KnowledgeBase#from]
  /// @param reasonerFactory makes the OWL reasoner; it must be sound and complete for the
  ///     ontology's language and at least ALC
  /// @return the reasoner, with the knowledge base ranked
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the OWL reasoner gets a basic check wrong or fails on it
  /// @throws ReasonerFailureException if the OWL reasoner fails on the knowledge base
  public static DefeasibleReasoner of(
      KnowledgeBase knowledgeBase, OWLReasonerFactory reasonerFactory) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    return new DefeasibleReasoner(knowledgeBase, CheckedReasonerFactory.check(reasonerFactory));
  }

  /// The ranking of the defaults. Available even when the knowledge base is inconsistent, to
  /// help find out why.
  ///
  /// @return the ranking
  public Ranking ranking() {
    return ranked.ranking();
  }

  /// Whether the knowledge base is consistent (docs/algorithms.md, Section 5). The other
  /// questions may only be asked when it is.
  ///
  /// @return true if the knowledge base has a model
  public boolean isConsistent() {
    return ranked.isConsistent();
  }

  /// The rank of a concept (docs/algorithms.md, Section 4).
  ///
  /// @param concept the concept
  /// @return its rank, from 0 to one above the highest rank of a default, or infinite when the
  ///     concept is unsatisfiable
  /// @throws NullPointerException if `concept` is null
  /// @throws IllegalStateException if the knowledge base is inconsistent
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public Rank rankOf(OWLClassExpression concept) {
    Objects.requireNonNull(concept, "concept");
    requireConsistent();
    return ranked.rankOf(concept);
  }

  /// Whether the strict subsumption `sub ⊑ sup` follows. Every closure gives the same answer
  /// (docs/algorithms.md, Section 6.1).
  ///
  /// @param sub the subclass
  /// @param sup the superclass
  /// @return true if `sub ⊑ sup` follows from the strict axioms, including those added by the
  ///     ranking
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalStateException if the knowledge base is inconsistent
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public boolean entailsSubsumption(OWLClassExpression sub, OWLClassExpression sup) {
    Objects.requireNonNull(sub, "sub");
    Objects.requireNonNull(sup, "sup");
    requireConsistent();
    return ranked.entailsSubsumption(sub, sup);
  }

  /// Whether the default `sub ⊑~ sup` follows in the given closure: whether typical instances of
  /// `sub` are instances of `sup` (docs/algorithms.md, Section 6).
  ///
  /// A default whose left side is unsatisfiable always follows (Section 6.2). Preferential
  /// closure is slow: each question makes a new OWL reasoner and ranks the knowledge base again.
  ///
  /// @param closure the closure to use
  /// @param sub the left side
  /// @param sup the right side
  /// @return true if the default follows
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalStateException if the knowledge base is inconsistent
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public boolean entailsDefault(Closure closure, OWLClassExpression sub, OWLClassExpression sup) {
    Objects.requireNonNull(closure, "closure");
    Objects.requireNonNull(sub, "sub");
    Objects.requireNonNull(sup, "sup");
    requireConsistent();
    if (!ranked.isSatisfiable(sub)) {
      return true;
    }
    if (closure == Closure.PREFERENTIAL) {
      return preferential(sub, sup);
    }
    Predicate<Collection<Default>> fitsSub = defaults -> ranked.fits(defaults, sub);
    return DefaultSelection.choices(closure, ranked.ranking(), fitsSub).stream()
        .allMatch(chosen -> ranked.entailsWithDefaults(chosen, sub, sup));
  }

  /// Disposes of the OWL reasoner. This instance must not be used afterwards.
  @Override
  public void close() {
    ranked.close();
  }

  /// `sub ⊑~ sup` is in the preferential closure exactly when `sub` has infinite rank once the
  /// default `sub ⊑~ ¬sup` is added and the knowledge base is ranked again (docs/algorithms.md,
  /// Section 6.3; proof in docs/proofs.md, Section 1). The assertions play no part.
  private boolean preferential(OWLClassExpression sub, OWLClassExpression sup) {
    List<Default> defaults = new ArrayList<>(knowledgeBase.defaults());
    defaults.add(new Default(sub, Concepts.not(sup)));
    var extended = new KnowledgeBase(knowledgeBase.strictAxioms(), defaults, Set.of());
    try (var reranked = RankedKnowledgeBase.of(extended, factory)) {
      return reranked.rankOf(sub) instanceof Rank.Infinite;
    }
  }

  private void requireConsistent() {
    if (!ranked.isConsistent()) {
      throw new IllegalStateException(
          "The knowledge base is inconsistent, so every question would hold. "
              + "Call isConsistent() before asking.");
    }
  }
}
