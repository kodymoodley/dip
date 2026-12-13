package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// Answers questions about individuals from the extensions of the assertions (docs/algorithms.md,
/// Section 7), working out the extensions of each cluster when first needed and remembering
/// them.
///
/// Not thread-safe: it uses the reasoner of a [RankedKnowledgeBase] and remembers what it has
/// worked out. Confine each instance to one thread, with the reasoner that owns it.
final class IndividualAnswers {

  private final RankedKnowledgeBase ranked;
  private final Set<OWLAxiom> assertions;
  private final Speedups speedups;

  /// The extensions of all the assertions in each closure, worked out when first needed.
  private final Map<Closure, List<Set<OWLAxiom>>> extensions = new EnumMap<>(Closure.class);

  /// The extensions of each cluster in each closure, worked out when first needed.
  private final Map<Closure, Map<Set<OWLAxiom>, List<Set<OWLAxiom>>>> clusterExtensions =
      new EnumMap<>(Closure.class);

  private @Nullable ClusterSplit split;

  /// Answers about the assertions of a consistent knowledge base, ranked in `ranked`.
  IndividualAnswers(RankedKnowledgeBase ranked, Set<OWLAxiom> assertions, Speedups speedups) {
    this.ranked = ranked;
    this.assertions = assertions;
    this.speedups = speedups;
  }

  /// Whether `concept(individual)` follows in every extension that the answer comes from.
  boolean inEveryExtension(
      Closure closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    return extensionsFor(closure, individual, concept).stream()
        .allMatch(extension -> ranked.entailsInstance(extension, individual, concept));
  }

  /// Whether `concept(individual)` follows in some extension that the answer comes from.
  boolean inSomeExtension(
      Closure closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    return extensionsFor(closure, individual, concept).stream()
        .anyMatch(extension -> ranked.entailsInstance(extension, individual, concept));
  }

  /// The distinct extensions of all the assertions: every combination of one extension of each
  /// cluster.
  List<Set<OWLAxiom>> extensions(Closure closure) {
    List<Set<OWLAxiom>> known = extensions.get(closure);
    if (known != null) {
      return known;
    }
    List<Set<OWLAxiom>> combined = combinedExtensions(closure, split().clusters());
    extensions.put(closure, combined);
    return combined;
  }

  /// The extensions that the answers about the individual come from (docs/algorithms.md,
  /// Section 7, "Clusters"): every combination of one extension of each cluster that the
  /// question involves. Those are the individual's own cluster and the cluster of each
  /// individual that the concept names, such as John in `friendOf value John`. When something
  /// other than the assertions can link individuals, or the concept uses the top object or data
  /// property, the question involves all of them.
  ///
  /// An individual not named in the assertions has no assertions, so it is given its defaults
  /// after the others, at the end of each of these extensions.
  private List<Set<OWLAxiom>> extensionsFor(
      Closure closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    ClusterSplit known = split();
    Set<Set<OWLAxiom>> involved = new LinkedHashSet<>();
    Set<OWLAxiom> own = known.clusterOf().get(individual);
    if (own != null) {
      involved.add(own);
    }
    if (known.independent() && !Clusters.linksEveryIndividual(concept)) {
      for (OWLNamedIndividual named : concept.individualsInSignature().toList()) {
        Set<OWLAxiom> cluster = known.clusterOf().get(named);
        if (cluster != null) {
          involved.add(cluster);
        }
      }
    } else {
      involved.addAll(known.clusters());
    }
    List<Set<OWLAxiom>> combined = combinedExtensions(closure, involved);
    if (own != null) {
      return combined;
    }
    Set<Set<OWLAxiom>> withIndividual = new LinkedHashSet<>();
    for (Set<OWLAxiom> extension : combined) {
      withIndividual.addAll(Extensions.afterDefaultsGiven(closure, ranked, extension, individual));
    }
    return List.copyOf(withIndividual);
  }

  /// Every combination of one extension of each of the clusters. Clusters share no individuals,
  /// so the combinations are distinct. One combination, the empty set, when there are no
  /// clusters.
  private List<Set<OWLAxiom>> combinedExtensions(
      Closure closure, Collection<Set<OWLAxiom>> clusters) {
    List<Set<OWLAxiom>> combined = List.of(Set.of());
    for (Set<OWLAxiom> cluster : clusters) {
      List<Set<OWLAxiom>> next = new ArrayList<>();
      for (Set<OWLAxiom> before : combined) {
        for (Set<OWLAxiom> part : clusterExtensions(closure, cluster)) {
          Set<OWLAxiom> union = new LinkedHashSet<>(before);
          union.addAll(part);
          next.add(Ordered.copyOf(union));
        }
      }
      combined = next;
    }
    return List.copyOf(combined);
  }

  /// The extensions of one cluster in the closure, worked out when first needed.
  private List<Set<OWLAxiom>> clusterExtensions(Closure closure, Set<OWLAxiom> cluster) {
    Map<Set<OWLAxiom>, List<Set<OWLAxiom>>> byCluster =
        clusterExtensions.computeIfAbsent(closure, _ -> new HashMap<>());
    List<Set<OWLAxiom>> known = byCluster.get(cluster);
    if (known != null) {
      return known;
    }
    List<Set<OWLAxiom>> found = Extensions.of(closure, ranked, cluster, speedups);
    byCluster.put(cluster, found);
    return found;
  }

  /// How the assertions split into clusters, worked out when first needed. With the speed-ups
  /// off, all assertions form one cluster.
  private ClusterSplit split() {
    ClusterSplit known = split;
    if (known != null) {
      return known;
    }
    boolean independent =
        speedups == Speedups.ON && Clusters.independent(ranked.ranking(), assertions);
    List<Set<OWLAxiom>> clusters =
        independent || assertions.isEmpty() ? Clusters.of(assertions) : List.of(assertions);
    Map<OWLNamedIndividual, Set<OWLAxiom>> clusterOf = new HashMap<>();
    for (Set<OWLAxiom> cluster : clusters) {
      for (OWLNamedIndividual individual : Extensions.individualsOf(cluster)) {
        clusterOf.put(individual, cluster);
      }
    }
    ClusterSplit found = new ClusterSplit(independent, clusters, Map.copyOf(clusterOf));
    split = found;
    return found;
  }

  /// The clusters of the assertions, the cluster of each individual named in them, and whether
  /// nothing but the assertions links individuals. When something else can, all assertions form
  /// one cluster.
  private record ClusterSplit(
      boolean independent,
      List<Set<OWLAxiom>> clusters,
      Map<OWLNamedIndividual, Set<OWLAxiom>> clusterOf) {}
}
