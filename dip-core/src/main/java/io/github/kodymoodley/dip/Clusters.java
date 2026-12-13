package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLIndividual;
import org.semanticweb.owlapi.model.OWLObject;

/// Splits assertions into clusters: groups whose individuals are linked, directly or through
/// other assertions of the group (docs/algorithms.md, Section 7, "Clusters"). An individual's
/// defaults depend only on the assertions of its own cluster, so questions about it need only
/// that cluster, and the orders of the individuals only range over one cluster at a time.
///
/// This holds only when nothing but the assertions links individuals. A nominal in the strict
/// axioms or in a default, the top object or data property, a `HasKey` axiom or a SWRL rule can
/// link individuals that share no assertion, so then all assertions form one cluster. A
/// question can link them too: one that uses the top object or data property involves every
/// cluster (see [#linksEveryIndividual]).
///
/// Stateless and safe to use from any thread.
final class Clusters {

  private Clusters() {}

  /// Whether nothing but the assertions can link individuals, so that clusters can be used.
  static boolean independent(Ranking ranking, Set<OWLAxiom> assertions) {
    List<OWLAxiom> rules = new ArrayList<>(ranking.strictAxioms());
    for (Default d : ranking.fromRank(0)) {
      rules.add(d.asSubClassOf());
    }
    for (OWLAxiom axiom : rules) {
      boolean namesIndividuals =
          axiom.individualsInSignature().findAny().isPresent()
              || axiom.anonymousIndividuals().findAny().isPresent();
      if (namesIndividuals
          || axiom.isOfType(AxiomType.HAS_KEY)
          || axiom.isOfType(AxiomType.SWRL_RULE)
          || usesTopProperty(axiom)) {
        return false;
      }
    }
    return assertions.stream().noneMatch(Clusters::usesTopProperty);
  }

  /// The assertions split into clusters, in the order of their first assertion. Each assertion
  /// is in exactly one cluster. Call this only when [#independent] is true.
  static List<Set<OWLAxiom>> of(Set<OWLAxiom> assertions) {
    Map<OWLIndividual, OWLIndividual> parent = new HashMap<>();
    for (OWLAxiom assertion : assertions) {
      List<OWLIndividual> linked = individualsOf(assertion).toList();
      for (OWLIndividual individual : linked) {
        join(parent, linked.getFirst(), individual);
      }
    }
    Map<OWLIndividual, List<OWLAxiom>> byCluster = new LinkedHashMap<>();
    for (OWLAxiom assertion : assertions) {
      OWLIndividual root = root(parent, individualsOf(assertion).findFirst().orElseThrow());
      byCluster.computeIfAbsent(root, _ -> new ArrayList<>()).add(assertion);
    }
    List<Set<OWLAxiom>> clusters = new ArrayList<>();
    for (List<OWLAxiom> cluster : byCluster.values()) {
      clusters.add(Ordered.copyOf(cluster));
    }
    return List.copyOf(clusters);
  }

  private static Stream<OWLIndividual> individualsOf(OWLAxiom assertion) {
    return Stream.concat(assertion.individualsInSignature(), assertion.anonymousIndividuals());
  }

  /// Whether a question about `concept` can depend on every cluster, not only on the clusters of
  /// the individuals it names. It can when the concept uses the top object or data property,
  /// which links every pair of individuals: `topObjectProperty some C` holds for an individual
  /// when any individual is a C (docs/proofs.md, Section 3.3).
  static boolean linksEveryIndividual(OWLClassExpression concept) {
    return usesTopProperty(concept);
  }

  private static boolean usesTopProperty(OWLObject object) {
    return object.containsEntityInSignature(Concepts.factory().getOWLTopObjectProperty())
        || object.containsEntityInSignature(Concepts.factory().getOWLTopDataProperty());
  }

  private static void join(
      Map<OWLIndividual, OWLIndividual> parent, OWLIndividual a, OWLIndividual b) {
    OWLIndividual rootA = root(parent, a);
    OWLIndividual rootB = root(parent, b);
    if (!rootA.equals(rootB)) {
      parent.put(rootB, rootA);
    }
  }

  /// The individual that stands for the cluster of `x`. A root has no parent.
  private static OWLIndividual root(Map<OWLIndividual, OWLIndividual> parent, OWLIndividual x) {
    OWLIndividual current = x;
    for (OWLIndividual next = parent.get(current); next != null; next = parent.get(current)) {
      current = next;
    }
    return current;
  }
}
