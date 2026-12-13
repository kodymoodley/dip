package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.semanticweb.owlapi.model.OWLClassExpression;

/// Preferential closure for questions about concepts (docs/algorithms.md, Section 6.3). Unlike
/// the other closures, it does not choose defaults from the ranking, which is why it is not in
/// [DefaultSelection]: it ranks the knowledge base again with one more default.
///
/// Stateless and safe to use from any thread, but each question makes its own OWL reasoner.
final class PreferentialClosure {

  private PreferentialClosure() {}

  /// Whether `sub ⊑~ sup` is in the preferential closure: whether `sub` has infinite rank once
  /// the default `sub ⊑~ ¬sup` is added and the knowledge base is ranked again (proof in
  /// docs/proofs.md, Section 1). The assertions play no part.
  ///
  /// @throws ReasonerFailureException if the OWL reasoner fails
  static boolean entails(
      KnowledgeBase knowledgeBase,
      CheckedReasonerFactory factory,
      OWLClassExpression sub,
      OWLClassExpression sup) {
    List<Default> defaults = new ArrayList<>(knowledgeBase.defaults());
    defaults.add(new Default(sub, Concepts.not(sup)));
    var extended = KnowledgeBase.of(knowledgeBase.strictAxioms(), defaults, Set.of());
    try (var reranked = RankedKnowledgeBase.of(extended, factory)) {
      return reranked.rankOf(sub) instanceof Rank.Infinite;
    }
  }
}
