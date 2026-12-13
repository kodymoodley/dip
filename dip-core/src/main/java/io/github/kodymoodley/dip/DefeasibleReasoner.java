package io.github.kodymoodley.dip;

import java.util.Collection;
import java.util.List;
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
/// given to the [#builder], for example one saved with [SavedRanking]. An inconsistent knowledge base would
/// make every question hold, so questions about one throw instead; call [#isConsistent] first.
///
/// A question can take long, for example in lexicographic closure or about many individuals.
/// To stop it, interrupt the thread that asks: the question then throws
/// [ReasoningInterruptedException] at its next classical check. A classical check itself is not
/// stopped part way, so a single very hard check still runs to its end first.
///
/// Each instance holds an OWL reasoner, so close it when it is no longer needed. After that,
/// every question throws `IllegalStateException`. Not thread-safe, because OWL reasoners in
/// general are not. Confine each instance to one thread.
public final class DefeasibleReasoner implements AutoCloseable {

  private final KnowledgeBase knowledgeBase;
  private final CheckedReasonerFactory factory;
  private final RankedKnowledgeBase ranked;
  private final IndividualAnswers individuals;

  private boolean closed;

  /// Only stores its arguments, so it cannot fail after the OWL reasoner of `ranked` exists.
  private DefeasibleReasoner(
      KnowledgeBase knowledgeBase,
      CheckedReasonerFactory factory,
      RankedKnowledgeBase ranked,
      Speedups speedups) {
    this.knowledgeBase = knowledgeBase;
    this.factory = factory;
    this.ranked = ranked;
    this.individuals = new IndividualAnswers(ranked, knowledgeBase.assertions(), speedups);
  }

  /// A reasoner for the knowledge base that uses HermiT for classical checks and ranks the
  /// knowledge base now. Use [#builder] for another OWL reasoner or a ranking computed before.
  ///
  /// @param knowledgeBase the knowledge base, for example from [KnowledgeBase#from]
  /// @return the reasoner, with the knowledge base ranked
  /// @throws NullPointerException if `knowledgeBase` is null
  /// @throws ReasonerFailureException if HermiT fails on the knowledge base
  /// @throws ReasoningInterruptedException if the thread is interrupted
  public static DefeasibleReasoner of(KnowledgeBase knowledgeBase) {
    return builder(knowledgeBase).build();
  }

  /// A builder for a reasoner for the knowledge base, to choose the OWL reasoner for classical
  /// checks or give a ranking computed before.
  ///
  /// @param knowledgeBase the knowledge base, for example from [KnowledgeBase#from]
  /// @return the builder
  /// @throws NullPointerException if `knowledgeBase` is null
  public static Builder builder(KnowledgeBase knowledgeBase) {
    return new Builder(Objects.requireNonNull(knowledgeBase, "knowledgeBase"));
  }

  /// Chooses how a [DefeasibleReasoner] is made. Each setting is optional:
  ///
  /// ```java
  /// try (var reasoner =
  ///     DefeasibleReasoner.builder(knowledgeBase)
  ///         .classicalReasoner(new ReasonerFactory())
  ///         .ranking(SavedRanking.load(knowledgeBase, file))
  ///         .build()) {
  ///   // ...
  /// }
  /// ```
  ///
  /// Not thread-safe. Use each builder in one thread.
  public static final class Builder {

    private final KnowledgeBase knowledgeBase;
    private @Nullable OWLReasonerFactory classicalReasoner;
    private @Nullable Ranking ranking;
    private Speedups speedups = Speedups.ON;

    private Builder(KnowledgeBase knowledgeBase) {
      this.knowledgeBase = knowledgeBase;
    }

    /// Uses the given OWL reasoner for classical checks instead of HermiT. It must be sound and
    /// complete for the ontology's language and at least ALC (docs/algorithms.md, Section 9).
    ///
    /// @param reasonerFactory makes the OWL reasoner
    /// @return this builder
    /// @throws NullPointerException if `reasonerFactory` is null
    public Builder classicalReasoner(OWLReasonerFactory reasonerFactory) {
      this.classicalReasoner = Objects.requireNonNull(reasonerFactory, "reasonerFactory");
      return this;
    }

    /// Uses a ranking computed before for this knowledge base, by [DefeasibleReasoner#ranking]
    /// or [SavedRanking#load], so that the knowledge base is not ranked again.
    ///
    /// @param ranking the ranking
    /// @return this builder
    /// @throws NullPointerException if `ranking` is null
    public Builder ranking(Ranking ranking) {
      this.ranking = Objects.requireNonNull(ranking, "ranking");
      return this;
    }

    /// Switches the speed-ups of [Speedups] on or off. For tests: no answer depends on them.
    Builder speedups(Speedups setting) {
      this.speedups = Objects.requireNonNull(setting, "setting");
      return this;
    }

    /// Makes the reasoner: checks the OWL reasoner, then ranks the knowledge base, unless a
    /// ranking was given, and checks whether the knowledge base is consistent.
    ///
    /// @return the reasoner
    /// @throws IllegalArgumentException if the OWL reasoner gets a basic check wrong or fails on
    ///     it, or if the ranking was computed for a different knowledge base
    /// @throws ReasonerFailureException if the OWL reasoner fails on the knowledge base
    /// @throws ReasoningInterruptedException if the thread is interrupted
    public DefeasibleReasoner build() {
      OWLReasonerFactory chosen = classicalReasoner;
      CheckedReasonerFactory checked =
          chosen == null ? CheckedReasonerFactory.hermit() : CheckedReasonerFactory.check(chosen);
      Ranking given = ranking;
      RankedKnowledgeBase ranked =
          given == null
              ? RankedKnowledgeBase.of(knowledgeBase, checked)
              : RankedKnowledgeBase.of(knowledgeBase, given, checked);
      return new DefeasibleReasoner(knowledgeBase, checked, ranked, speedups);
    }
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
  public boolean entailsStrictSubsumption(OWLClassExpression sub, OWLClassExpression sup) {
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
      case PREFERENTIAL -> PreferentialClosure.entails(knowledgeBase, factory, sub, sup);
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
  public boolean entailsStrictInstance(OWLNamedIndividual individual, OWLClassExpression concept) {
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
    requireQuestionAboutIndividual(closure, individual, concept);
    return individuals.inEveryExtension(closure, individual, concept);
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
    requireQuestionAboutIndividual(closure, individual, concept);
    return individuals.inSomeExtension(closure, individual, concept);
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
  /// There are as many as the combinations of the extensions of each cluster, which can be very
  /// many, so this is for tests only.
  ///
  /// @throws IllegalArgumentException for [Closure#PREFERENTIAL]
  /// @throws IllegalStateException if the knowledge base is inconsistent or the reasoner is closed
  List<Set<OWLAxiom>> extensions(Closure closure) {
    Objects.requireNonNull(closure, "closure");
    requireClosureForIndividuals(closure);
    requireConsistent();
    return individuals.extensions(closure);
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

  private static OWLNamedIndividual named(OWLIndividual individual, OWLAxiom axiom) {
    if (individual.isAnonymous()) {
      throw new IllegalArgumentException("The question names an anonymous individual: " + axiom);
    }
    return individual.asOWLNamedIndividual();
  }

  private void requireQuestionAboutIndividual(
      Closure closure, OWLNamedIndividual individual, OWLClassExpression concept) {
    Objects.requireNonNull(closure, "closure");
    Objects.requireNonNull(individual, "individual");
    Objects.requireNonNull(concept, "concept");
    requireClosureForIndividuals(closure);
    requireConsistent();
  }

  private static void requireClosureForIndividuals(Closure closure) {
    if (!closure.appliesToIndividuals()) {
      throw new IllegalArgumentException(
          "Preferential closure has no procedure for questions about individuals "
              + "(docs/algorithms.md, Section 10). Use one of the other closures.");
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
