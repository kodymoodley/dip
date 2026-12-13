package io.github.kodymoodley.dip.reference;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectPropertyAssertionAxiom;
import org.semanticweb.owlapi.model.OWLOntology;

/// The reference reasoner's answers for one ontology, so that the library's tests can compare
/// their answers with it on any knowledge base, not only on the test cases.
///
/// Slow on purpose: use it only on small knowledge bases. Not thread-safe.
public final class Reference {

  private final ReferenceReasoner reasoner;

  /// The extensions of each closure, by name, worked out when first needed.
  private final Map<String, Set<Set<OWLAxiom>>> extensions = new HashMap<>();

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

  /// Whether the axiom follows in the closure with the given name: for a `SubClassOf`,
  /// `EquivalentClasses` or `DisjointClasses` axiom, whether every default it gives when it is
  /// defeasible follows; for `ClassAssertion(C a)`, whether `C(a)` follows in every extension;
  /// and for `ObjectPropertyAssertion(r a b)`, the same for `r value b`.
  ///
  /// @throws IllegalArgumentException if the name or the type of axiom is not supported
  public boolean entails(String closure, OWLAxiom axiom) {
    OWLDataFactory df = OWLManager.getOWLDataFactory();
    return switch (axiom) {
      case OWLClassAssertionAxiom a ->
          entailsInstanceInEveryExtension(
              closure, a.getIndividual().asOWLNamedIndividual(), a.getClassExpression());
      case OWLObjectPropertyAssertionAxiom a ->
          entailsInstanceInEveryExtension(
              closure,
              a.getSubject().asOWLNamedIndividual(),
              df.getOWLObjectHasValue(a.getProperty(), a.getObject()));
      default ->
          KnowledgeBase.toDefaults(axiom, df).stream()
              .allMatch(d -> entailsDefault(closure, d.antecedent(), d.consequent()));
    };
  }

  /// The number of distinct extensions of the assertions in the closure with the given name:
  /// `rational`, `basicRelevant`, `minimalRelevant` or `lexicographic`, as in the test cases.
  ///
  /// @throws IllegalArgumentException if the name is not one of these
  public int extensionCount(String closure) {
    return extensions(closure).size();
  }

  /// Whether `concept(individual)` follows in every extension of the assertions, in the closure
  /// with the given name.
  ///
  /// @throws IllegalArgumentException if the name is not one of those of [#extensionCount]
  public boolean entailsInstanceInEveryExtension(
      String closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    return extensions(closure).stream().allMatch(e -> reasoner.instanceIn(e, individual, concept));
  }

  /// Whether `concept(individual)` follows in some extension of the assertions, in the closure
  /// with the given name.
  ///
  /// @throws IllegalArgumentException if the name is not one of those of [#extensionCount]
  public boolean entailsInstanceInSomeExtension(
      String closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    return extensions(closure).stream().anyMatch(e -> reasoner.instanceIn(e, individual, concept));
  }

  /// The distinct extensions of the assertions in the closure with the given name. Each holds
  /// the assertions and, for each individual, what the reference adds for its defaults.
  ///
  /// @throws IllegalArgumentException if the name is not one of those of [#extensionCount]
  public Set<Set<OWLAxiom>> extensions(String closure) {
    return extensions.computeIfAbsent(
        closure, name -> reasoner.extensions(ReferenceReasoner.aboxClosure(name)));
  }

  private static Set<OWLAxiom> asAxioms(List<Default> defaults) {
    Set<OWLAxiom> result = new HashSet<>();
    for (Default d : defaults) {
      result.add(d.asSubClassOf(OWLManager.getOWLDataFactory()));
    }
    return result;
  }
}
