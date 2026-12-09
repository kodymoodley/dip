package io.github.kodymoodley.dip;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClassAssertionAxiom;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLIndividual;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectPropertyAssertionAxiom;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/// Answers defeasible questions about a knowledge base: the ranking of its defaults, the rank of
/// a concept, whether a strict subsumption `C ⊑ D` or a default `C ⊑~ D` follows in each
/// closure (docs/algorithms.md, Sections 4 to 6), and what follows about individuals
/// (Section 7). [#entails] asks any of these questions as one axiom.
///
/// Every answer is reduced to classical checks, made by an OWL reasoner. HermiT is used unless
/// another reasoner is given. Any reasoner that is sound and complete for the ontology's
/// language and at least ALC can be used (docs/algorithms.md, Section 9).
///
/// The knowledge base is ranked when the reasoner is made, unless a ranking computed before is
/// given, for example one saved with [SavedRanking]. An inconsistent knowledge base would
/// make every question hold, so questions about one throw instead; call [#isConsistent] first.
///
/// A question can take long, for example in lexicographic closure or about many individuals.
/// To stop it, interrupt the thread that asks: the question then throws
/// [ReasoningInterruptedException] at its next classical check.
///
/// Each instance holds an OWL reasoner, so close it when it is no longer needed. After that,
/// every question throws `IllegalStateException`. Not thread-safe, because OWL reasoners in
/// general are not. Confine each instance to one thread.
public final class DefeasibleReasoner implements AutoCloseable {

  private final KnowledgeBase knowledgeBase;
  private final CheckedReasonerFactory factory;
  private final RankedKnowledgeBase ranked;

  /// The extensions of the whole ABox in each closure, worked out when first needed.
  private final Map<Closure, List<Set<OWLAxiom>>> extensions = new EnumMap<>(Closure.class);

  /// The extensions of each cluster in each closure, worked out when first needed.
  private final Map<Closure, Map<Set<OWLAxiom>, List<Set<OWLAxiom>>>> clusterExtensions =
      new EnumMap<>(Closure.class);

  private @Nullable ClusterSplit split;

  private boolean closed;

  /// Only stores its arguments, so it cannot fail after the OWL reasoner of `ranked` exists.
  private DefeasibleReasoner(
      KnowledgeBase knowledgeBase, CheckedReasonerFactory factory, RankedKnowledgeBase ranked) {
    this.knowledgeBase = knowledgeBase;
    this.factory = factory;
    this.ranked = ranked;
  }

  /// A reasoner that computes the ranking of the knowledge base now.
  private static DefeasibleReasoner getReasonerForComputingRanking(
      KnowledgeBase knowledgeBase, CheckedReasonerFactory factory) {
    return new DefeasibleReasoner(
        knowledgeBase, factory, RankedKnowledgeBase.of(knowledgeBase, factory));
  }

  /// A reasoner that uses a ranking computed before.
  private static DefeasibleReasoner withRanking(
      KnowledgeBase knowledgeBase, Ranking ranking, CheckedReasonerFactory factory) {
    return new DefeasibleReasoner(
        knowledgeBase, factory, RankedKnowledgeBase.of(knowledgeBase, ranking, factory));
  }

  /// A reasoner for the knowledge base that uses HermiT for classical checks.
  ///
  /// @param knowledgeBase the knowledge base, for example from [KnowledgeBase#from]
  /// @return the reasoner, with the knowledge base ranked
  /// @throws NullPointerException if `knowledgeBase` is null
  /// @throws ReasonerFailureException if HermiT fails on the knowledge base
  public static DefeasibleReasoner of(KnowledgeBase knowledgeBase) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    return getReasonerForComputingRanking(knowledgeBase, CheckedReasonerFactory.hermit());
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
    return getReasonerForComputingRanking(
        knowledgeBase, CheckedReasonerFactory.check(reasonerFactory));
  }

  /// A reasoner for the knowledge base with a ranking computed before, for example one read by
  /// [SavedRanking#load], so that the knowledge base is not ranked again. Uses HermiT.
  ///
  /// The ranks themselves are not checked, only that the ranking has the defaults and strict
  /// axioms of the knowledge base. A ranking that was not computed for this knowledge base, by
  /// [#ranking] or [SavedRanking], gives wrong answers.
  ///
  /// @param knowledgeBase the knowledge base
  /// @param ranking its ranking
  /// @return the reasoner
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the ranking does not have the defaults and strict
  ///     axioms of the knowledge base
  /// @throws ReasonerFailureException if HermiT fails on the knowledge base
  public static DefeasibleReasoner of(KnowledgeBase knowledgeBase, Ranking ranking) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(ranking, "ranking");
    return withRanking(knowledgeBase, ranking, CheckedReasonerFactory.hermit());
  }

  /// A reasoner for the knowledge base with a ranking computed before, using the given OWL
  /// reasoner for classical checks. As for [#of(KnowledgeBase, Ranking)], the ranks themselves
  /// are not checked.
  ///
  /// @param knowledgeBase the knowledge base
  /// @param ranking its ranking
  /// @param reasonerFactory makes the OWL reasoner; it must be sound and complete for the
  ///     ontology's language and at least ALC
  /// @return the reasoner
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the ranking does not have the defaults and strict
  ///     axioms of the knowledge base, or if the OWL reasoner gets a basic check wrong or fails
  ///     on it
  /// @throws ReasonerFailureException if the OWL reasoner fails on the knowledge base
  public static DefeasibleReasoner of(
      KnowledgeBase knowledgeBase, Ranking ranking, OWLReasonerFactory reasonerFactory) {
    Objects.requireNonNull(knowledgeBase, "knowledgeBase");
    Objects.requireNonNull(ranking, "ranking");
    return withRanking(knowledgeBase, ranking, CheckedReasonerFactory.check(reasonerFactory));
  }

  /// The ranking of the defaults. Available even when the knowledge base is inconsistent, to
  /// help find out why.
  ///
  /// @return the ranking
  /// @throws IllegalStateException if the reasoner is closed
  public Ranking ranking() {
    requireOpen();
    return ranked.ranking();
  }

  /// Whether the knowledge base is consistent (docs/algorithms.md, Section 5). The other
  /// questions may only be asked when it is.
  ///
  /// @return true if the knowledge base has a model
  /// @throws IllegalStateException if the reasoner is closed
  public boolean isConsistent() {
    requireOpen();
    return ranked.isConsistent();
  }

  /// The rank of a concept (docs/algorithms.md, Section 4).
  ///
  /// @param concept the concept
  /// @return its rank, from 0 to one above the highest rank of a default, or infinite when the
  ///     concept is unsatisfiable
  /// @throws NullPointerException if `concept` is null
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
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
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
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
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public boolean entailsDefault(Closure closure, OWLClassExpression sub, OWLClassExpression sup) {
    Objects.requireNonNull(closure, "closure");
    Objects.requireNonNull(sub, "sub");
    Objects.requireNonNull(sup, "sup");
    requireConsistent();
    if (!ranked.isSatisfiable(sub)) {
      return true;
    }
    return switch (closure) {
      case PREFERENTIAL -> preferential(sub, sup);
      case RATIONAL, BASIC_RELEVANT, MINIMAL_RELEVANT, LEXICOGRAPHIC -> {
        Predicate<Collection<Default>> fitsSub = defaults -> ranked.fits(defaults, sub);
        yield DefaultSelection.choices(closure, ranked.ranking(), fitsSub).stream()
            .allMatch(chosen -> ranked.entailsWithDefaults(chosen, sub, sup));
      }
    };
  }

  /// Whether the strict assertion `concept(individual)` follows from the strict axioms and the
  /// assertions, without defaults. Every closure gives this answer when no default applies.
  ///
  /// @param individual the individual
  /// @param concept the concept
  /// @return true if the individual is an instance of the concept in every model of the strict
  ///     axioms, including those added by the ranking, and the assertions
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public boolean entailsInstance(OWLNamedIndividual individual, OWLClassExpression concept) {
    Objects.requireNonNull(individual, "individual");
    Objects.requireNonNull(concept, "concept");
    requireConsistent();
    return ranked.entailsInstance(knowledgeBase.assertions(), individual, concept);
  }

  /// Whether the individual is presumably an instance of the concept in the given closure: whether
  /// `concept(individual)` follows in every extension of the assertions (docs/algorithms.md,
  /// Section 7). This is the usual answer for individuals.
  ///
  /// An individual not named in the assertions gets its defaults after the named ones. When
  /// neither the strict axioms nor the concept have nominals, it is answered like the concept
  /// `owl:Thing`.
  ///
  /// The answer comes from the extensions of the individual's cluster, the individuals linked to
  /// it by assertions, together with the clusters of the individuals the concept names
  /// (docs/algorithms.md, Section 7). The first question for a cluster and a
  /// closure works out its extensions. In rational and lexicographic closure there is often
  /// just one, found quickly. Otherwise every order of the cluster's individuals must be tried,
  /// and the work about doubles with each individual more in the cluster.
  ///
  /// @param closure the closure to use; not preferential closure
  /// @param individual the individual
  /// @param concept the concept
  /// @return true if the individual is an instance of the concept in every extension
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException for [Closure#PREFERENTIAL], which has no procedure for
  ///     individuals
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public boolean entailsInstanceInEveryExtension(
      Closure closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    Objects.requireNonNull(concept, "concept");
    return extensionsFor(closure, individual, concept).stream()
        .allMatch(extension -> ranked.entailsInstance(extension, individual, concept));
  }

  /// Whether `concept(individual)` follows in at least one extension of the assertions in the
  /// given closure (docs/algorithms.md, Section 7). Weaker than
  /// [#entailsInstanceInEveryExtension]; useful to explain why an answer is no. Otherwise the
  /// same as that method.
  ///
  /// @param closure the closure to use; not preferential closure
  /// @param individual the individual
  /// @param concept the concept
  /// @return true if the individual is an instance of the concept in some extension
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException for [Closure#PREFERENTIAL], which has no procedure for
  ///     individuals
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public boolean entailsInstanceInSomeExtension(
      Closure closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    Objects.requireNonNull(concept, "concept");
    return extensionsFor(closure, individual, concept).stream()
        .anyMatch(extension -> ranked.entailsInstance(extension, individual, concept));
  }

  /// Whether the axiom follows in the given closure, asked the usual way for its type:
  ///
  /// - `SubClassOf`, `EquivalentClasses` and `DisjointClasses`: whether every default follows
  ///   that the axiom gives when it is defeasible (docs/algorithms.md, Section 2), as with
  ///   [#entailsDefault]. `SubClassOf(C D)` asks about the default `C ⊑~ D`, and
  ///   `DisjointClasses(C D E)` about one default for each pair of classes.
  /// - `ClassAssertion(C a)`: whether `a` is presumably an instance of `C`, as with
  ///   [#entailsInstanceInEveryExtension].
  /// - `ObjectPropertyAssertion(r a b)`: the same for the concept `r value b`, which holds for
  ///   `a` exactly when the assertion does.
  ///
  /// The axiom's annotations play no part. The question is the axiom as OWLAPI holds it, and
  /// OWLAPI changes some axioms when it makes them: it keeps each class of an n-ary axiom once,
  /// and it writes `DisjointClasses(C C)` as `DisjointClasses(owl:Thing C)`.
  ///
  /// @param closure the closure to use; not preferential closure for an assertion
  /// @param axiom the question
  /// @return true if the axiom follows
  /// @throws NullPointerException if an argument is null
  /// @throws IllegalArgumentException if the axiom is of another type, if an assertion names an
  ///     anonymous individual, or for [Closure#PREFERENTIAL] with an assertion
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public boolean entails(Closure closure, OWLAxiom axiom) {
    Objects.requireNonNull(closure, "closure");
    Objects.requireNonNull(axiom, "axiom");
    Optional<List<Default>> defaults = Default.forClassAxiom(axiom);
    if (defaults.isPresent()) {
      return defaults.orElseThrow().stream()
          .allMatch(d -> entailsDefault(closure, d.antecedent(), d.consequent()));
    }
    return switch (axiom) {
      case OWLClassAssertionAxiom a ->
          entailsInstanceInEveryExtension(
              closure, named(a.getIndividual(), axiom), a.getClassExpression());
      case OWLObjectPropertyAssertionAxiom a ->
          entailsInstanceInEveryExtension(
              closure,
              named(a.getSubject(), axiom),
              Concepts.factory()
                  .getOWLObjectHasValue(a.getProperty(), named(a.getObject(), axiom)));
      default ->
          throw new IllegalArgumentException(
              "Only SubClassOf, EquivalentClasses, DisjointClasses, ClassAssertion and"
                  + " ObjectPropertyAssertion axioms can be asked: "
                  + axiom);
    };
  }

  /// The distinct extensions of the assertions in the given closure (docs/algorithms.md,
  /// Section 7). Each one holds the assertions of the knowledge base and, for each individual
  /// named in them that gets defaults, the assertion that it satisfies their materialisations.
  /// Rational closure often has one extension; individuals linked by roles can have several.
  ///
  /// @param closure the closure to use; not preferential closure
  /// @return the extensions, at least one
  /// @throws NullPointerException if `closure` is null
  /// @throws IllegalArgumentException for [Closure#PREFERENTIAL], which has no procedure for
  ///     individuals
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
  /// @throws ReasonerFailureException if the OWL reasoner fails
  public List<Set<OWLAxiom>> extensions(Closure closure) {
    Objects.requireNonNull(closure, "closure");
    requireClosureForIndividuals(closure);
    requireConsistent();
    List<Set<OWLAxiom>> known = extensions.get(closure);
    if (known != null) {
      return known;
    }
    List<Set<OWLAxiom>> combined = combinedExtensions(closure, split().clusters());
    extensions.put(closure, combined);
    return combined;
  }

  /// Disposes of the OWL reasoner. After that, every question throws `IllegalStateException`.
  /// Closing a closed reasoner does nothing.
  @Override
  public void close() {
    if (!closed) {
      closed = true;
      ranked.close();
    }
  }

  /// The extensions that the answers about the individual come from (docs/algorithms.md,
  /// Section 7, "Clusters"): every combination of one extension of each cluster that the
  /// question involves. Those are the individual's own cluster and the cluster of each
  /// individual that the concept names, such as John in `friendOf value John`. When something
  /// other than the assertions can link individuals, the question involves all of them.
  ///
  /// An individual not named in the assertions has no assertions, so it is given its defaults
  /// after the others, at the end of each of these extensions.
  private List<Set<OWLAxiom>> extensionsFor(
      Closure closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    Objects.requireNonNull(closure, "closure");
    Objects.requireNonNull(individual, "individual");
    requireClosureForIndividuals(closure);
    requireConsistent();
    ClusterSplit split = split();
    Set<Set<OWLAxiom>> involved = new LinkedHashSet<>();
    Set<OWLAxiom> own = split.clusterOf().get(individual);
    if (own != null) {
      involved.add(own);
    }
    if (split.independent()) {
      for (OWLNamedIndividual named : concept.individualsInSignature().toList()) {
        Set<OWLAxiom> cluster = split.clusterOf().get(named);
        if (cluster != null) {
          involved.add(cluster);
        }
      }
    } else {
      involved.addAll(split.clusters());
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
    List<Set<OWLAxiom>> found = Extensions.of(closure, ranked, cluster);
    byCluster.put(cluster, found);
    return found;
  }

  /// How the assertions split into clusters, worked out when first needed.
  private ClusterSplit split() {
    ClusterSplit known = split;
    if (known != null) {
      return known;
    }
    Set<OWLAxiom> assertions = knowledgeBase.assertions();
    boolean independent = Clusters.independent(ranked.ranking(), assertions);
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

  private static OWLNamedIndividual named(OWLIndividual individual, OWLAxiom axiom) {
    if (individual.isAnonymous()) {
      throw new IllegalArgumentException("The question names an anonymous individual: " + axiom);
    }
    return individual.asOWLNamedIndividual();
  }

  private static void requireClosureForIndividuals(Closure closure) {
    if (!closure.appliesToIndividuals()) {
      throw new IllegalArgumentException(
          "Preferential closure has no procedure for questions about individuals "
              + "(docs/algorithms.md, Section 10). Use one of the other closures.");
    }
  }

  /// `sub ⊑~ sup` is in the preferential closure exactly when `sub` has infinite rank once the
  /// default `sub ⊑~ ¬sup` is added and the knowledge base is ranked again (docs/algorithms.md,
  /// Section 6.3; proof in docs/proofs.md, Section 1). The assertions play no part.
  private boolean preferential(OWLClassExpression sub, OWLClassExpression sup) {
    List<Default> defaults = new ArrayList<>(knowledgeBase.defaults());
    defaults.add(new Default(sub, Concepts.not(sup)));
    var extended = KnowledgeBase.of(knowledgeBase.strictAxioms(), defaults, Set.of());
    try (var reranked = RankedKnowledgeBase.of(extended, factory)) {
      return reranked.rankOf(sub) instanceof Rank.Infinite;
    }
  }

  private void requireOpen() {
    if (closed) {
      throw new IllegalStateException("The reasoner is closed");
    }
  }

  private void requireConsistent() {
    requireOpen();
    if (!ranked.isConsistent()) {
      throw new IllegalStateException(
          "The knowledge base is inconsistent, so every question would hold. "
              + "Call isConsistent() before asking.");
    }
  }
}
