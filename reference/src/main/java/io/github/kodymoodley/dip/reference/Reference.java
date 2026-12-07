package io.github.kodymoodley.dip.reference;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLOntology;

/// The reference reasoner's answers for one ontology, so that the library's tests can compare
/// their answers with it on any knowledge base, not only on the test cases.
///
/// Slow on purpose: use it only on small knowledge bases. Not thread-safe.
public final class Reference {

  private final ReferenceReasoner reasoner;

  /// Reads the knowledge base in `ontology` as the reference reasoner does, and ranks it.
  ///
  /// @throws IllegalArgumentException if an axiom of an unsupported type is marked defeasible
  public Reference(OWLOntology ontology) {
    this.reasoner =
        new ReferenceReasoner(
            KnowledgeBase.from(ontology, KnowledgeBase.DEFEASIBLE), new Classical());
  }

  /// Whether the knowledge base is consistent.
  public boolean isConsistent() {
    return reasoner.consistent();
  }

  /// The defaults of each finite rank, from rank 0 up, each written as `C SubClassOf D`.
  public List<Set<OWLAxiom>> ranks() {
    return reasoner.ranking().ranks().stream().map(Reference::asAxioms).toList();
  }

  /// Whether `sub SubClassOf sup` follows.
  public boolean entailsSubsumption(OWLClassExpression sub, OWLClassExpression sup) {
    return reasoner.classical(sub, sup);
  }

  /// Whether `sub |~ sup` follows in the closure with the given name: `preferential`,
  /// `rational`, `basicRelevant`, `minimalRelevant` or `lexicographic`, as in the test cases.
  ///
  /// @throws IllegalArgumentException if the name is not one of these
  public boolean entailsDefault(String closure, OWLClassExpression sub, OWLClassExpression sup) {
    return reasoner.entailsDefault(closure, sub, sup);
  }

  private static Set<OWLAxiom> asAxioms(List<Default> defaults) {
    Set<OWLAxiom> result = new HashSet<>();
    for (Default d : defaults) {
      result.add(d.asSubClassOf(OWLManager.getOWLDataFactory()));
    }
    return result;
  }
}
