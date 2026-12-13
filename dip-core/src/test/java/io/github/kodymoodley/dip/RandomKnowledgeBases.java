package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAnnotation;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;

/// Small random knowledge bases for tests that compare answers or check properties on many
/// inputs. The same seed always gives the same knowledge base, so a failure can be repeated.
///
/// There are two kinds. [#mixed] uses four classes and one role, small enough that the
/// defaults often interact; its concepts are a class or its complement, the intersection or
/// union of two such, or an existential or universal restriction on one. [#taxonomy] has the
/// shape of the papers' examples: a hierarchy of kinds with typical properties that more
/// specific kinds override, which is where the stronger closures give different answers.
final class RandomKnowledgeBases {

  private static final List<OWLClass> CLASSES =
      List.of(Owl.cls("A"), Owl.cls("B"), Owl.cls("C"), Owl.cls("D"));
  private static final OWLObjectProperty ROLE = Owl.property("r");
  private static final OWLAnnotation DEFEASIBLE =
      DF.getOWLAnnotation(
          DF.getOWLAnnotationProperty(KnowledgeBase.DEFEASIBLE_PROPERTY), DF.getOWLLiteral(true));

  /// The individuals that [#mixedWithAssertions] and [#linked] make assertions about.
  private static final List<OWLNamedIndividual> INDIVIDUALS =
      List.of(Owl.individual("a"), Owl.individual("b"), Owl.individual("c"));

  /// Kinds and properties for [#taxonomy].
  private static final List<OWLClass> KINDS = List.of(Owl.cls("K0"), Owl.cls("K1"), Owl.cls("K2"));

  private static final List<OWLClass> PROPERTIES =
      List.of(Owl.cls("P"), Owl.cls("Q"), Owl.cls("R"), Owl.cls("S"));

  /// The most defaults [#mixed] makes. Kept small because the reference reasoner tries every
  /// subset of the defaults.
  private static final int MAX_MIXED_DEFAULTS = 5;

  /// The system property that sets the first seed. Every build uses the same seeds, starting at
  /// 0; the nightly workflow sets this to try new ones. A failure names its seed, and running the
  /// tests with `-Ddip.firstSeed=` set to that seed repeats it.
  static final String FIRST_SEED_PROPERTY = "dip.firstSeed";

  private RandomKnowledgeBases() {}

  /// The seeds for `count` random knowledge bases, starting at [#FIRST_SEED_PROPERTY].
  static IntStream seeds(int count) {
    int first = Integer.getInteger(FIRST_SEED_PROPERTY, 0);
    return IntStream.range(first, first + count);
  }

  /// A chain of kinds `K2 ⊑ K1 ⊑ K0` with 4 to 8 defaults `Ki ⊑~ P` or `Ki ⊑~ ¬P` for a
  /// property P. A more specific kind often contradicts what a more general one usually has,
  /// while its other typical properties play no part in the conflict.
  static OWLOntology taxonomy(Random random) {
    List<OWLAxiom> axioms = new ArrayList<>();
    for (int i = 1; i < KINDS.size(); i++) {
      axioms.add(DF.getOWLSubClassOfAxiom(KINDS.get(i), KINDS.get(i - 1)));
    }
    for (int i = 4 + random.nextInt(5); i > 0; i--) {
      OWLClass kind = KINDS.get(random.nextInt(KINDS.size()));
      OWLClass property = PROPERTIES.get(random.nextInt(PROPERTIES.size()));
      OWLClassExpression value = random.nextBoolean() ? property : Concepts.not(property);
      axioms.add(DF.getOWLSubClassOfAxiom(kind, value, Set.of(DEFEASIBLE)));
    }
    return create(axioms);
  }

  /// The chain of kinds `K2 ⊑ K1 ⊑ K0`. K0 typically has 2 to 4 of the properties, each or its
  /// complement; K1 typically has 0 to 2 more, often the opposite of one of K0's. Then 1 to 3
  /// strict exceptions for K1 or K2 deny one of K0's typical properties, outright or when the kind
  /// has another of them: `K ⊑ ¬M` or `K ⊓ L ⊑ ¬M`. Such exceptions make some sets of K0's
  /// defaults conflict for the more specific kind while others do not, which is where basic
  /// relevant, minimal relevant and lexicographic closure differ, as in the cases
  /// `lc-cardinality`, `lc-two-bases` and `relevant-basic-vs-minimal`.
  static OWLOntology conflicts(Random random) {
    List<OWLAxiom> axioms = new ArrayList<>();
    for (int i = 1; i < KINDS.size(); i++) {
      axioms.add(DF.getOWLSubClassOfAxiom(KINDS.get(i), KINDS.get(i - 1)));
    }
    List<OWLClass> shuffled = new ArrayList<>(PROPERTIES);
    Collections.shuffle(shuffled, random);
    List<OWLClassExpression> typical = new ArrayList<>();
    for (OWLClass property : shuffled.subList(0, 2 + random.nextInt(3))) {
      typical.add(random.nextBoolean() ? property : Concepts.not(property));
    }
    for (OWLClassExpression value : typical) {
      axioms.add(DF.getOWLSubClassOfAxiom(KINDS.getFirst(), value, Set.of(DEFEASIBLE)));
    }
    for (int i = random.nextInt(3); i > 0; i--) {
      OWLClassExpression value =
          random.nextBoolean() ? Concepts.not(pick(random, typical)) : propertyOrComplement(random);
      axioms.add(DF.getOWLSubClassOfAxiom(KINDS.get(1), value, Set.of(DEFEASIBLE)));
    }
    List<OWLClass> specific = KINDS.subList(1, KINDS.size());
    for (int i = 1 + random.nextInt(3); i > 0; i--) {
      OWLClassExpression kind = pick(random, specific);
      OWLClassExpression exception =
          random.nextBoolean() ? kind : Concepts.and(List.of(kind, pick(random, typical)));
      axioms.add(DF.getOWLSubClassOfAxiom(exception, Concepts.not(pick(random, typical))));
    }
    return create(axioms);
  }

  /// A question `sub |~ sup` for a random knowledge base.
  ///
  /// @param sub the left side
  /// @param sup the right side
  record ConceptQuestion(OWLClassExpression sub, OWLClassExpression sup) {}

  /// `count` questions for a knowledge base from [#conflicts]: whether K1 or K2, alone or with a
  /// property or its complement, which is often exceptional, typically has a property or its
  /// complement.
  static List<ConceptQuestion> conflictQuestions(Random random, int count) {
    List<OWLClass> specific = KINDS.subList(1, KINDS.size());
    List<ConceptQuestion> questions = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      OWLClass kind = pick(random, specific);
      OWLClassExpression sub =
          random.nextBoolean() ? kind : Concepts.and(List.of(kind, propertyOrComplement(random)));
      questions.add(new ConceptQuestion(sub, propertyOrComplement(random)));
    }
    return List.copyOf(questions);
  }

  private static OWLClassExpression propertyOrComplement(Random random) {
    OWLClass property = pick(random, PROPERTIES);
    return random.nextBoolean() ? property : Concepts.not(property);
  }

  /// An ontology with 2 to [#MAX_MIXED_DEFAULTS] defaults and 0 to 2 strict subclass axioms.
  static OWLOntology mixed(Random random) {
    return create(mixedAxioms(random));
  }

  /// An ontology like [#mixed], with 1 to 3 class assertions and 0 to 2 role assertions about
  /// [#INDIVIDUALS]. Each class assertion is a random concept.
  static OWLOntology mixedWithAssertions(Random random) {
    List<OWLAxiom> axioms = mixedAxioms(random);
    for (int i = 1 + random.nextInt(3); i > 0; i--) {
      axioms.add(DF.getOWLClassAssertionAxiom(concept(random), pick(random, INDIVIDUALS)));
    }
    axioms.addAll(roleAssertions(random, random.nextInt(3)));
    return create(axioms);
  }

  /// Individuals linked by the role, each an instance of A or B, with 3 to 5 defaults `A ⊑~ L`,
  /// `A ⊑~ ∀r.L` and the same for B, where L is C or ¬C. Each role assertion links two different
  /// individuals. A default about the role successors of one individual can then conflict with
  /// the defaults of its successor, so the order in which the individuals get their defaults
  /// matters and there can be several extensions, as in the case `abox-nixon`. About 4 in 10 of
  /// these knowledge bases have several extensions in some closure.
  static OWLOntology linked(Random random) {
    List<OWLClass> antecedents = CLASSES.subList(0, 2);
    List<OWLClass> consequents = CLASSES.subList(2, 3);
    List<OWLAxiom> axioms = new ArrayList<>();
    for (int i = 3 + random.nextInt(3); i > 0; i--) {
      OWLClass named = pick(random, consequents);
      OWLClassExpression value = random.nextBoolean() ? named : Concepts.not(named);
      OWLClassExpression consequent =
          random.nextBoolean() ? value : DF.getOWLObjectAllValuesFrom(ROLE, value);
      axioms.add(
          DF.getOWLSubClassOfAxiom(pick(random, antecedents), consequent, Set.of(DEFEASIBLE)));
    }
    for (OWLNamedIndividual individual : INDIVIDUALS) {
      axioms.add(DF.getOWLClassAssertionAxiom(pick(random, antecedents), individual));
    }
    for (int i = 1 + random.nextInt(3); i > 0; i--) {
      List<OWLNamedIndividual> others = new ArrayList<>(INDIVIDUALS);
      OWLNamedIndividual subject = others.remove(random.nextInt(others.size()));
      axioms.add(DF.getOWLObjectPropertyAssertionAxiom(ROLE, subject, pick(random, others)));
    }
    return create(axioms);
  }

  /// Knowledge bases with assertions of either kind, chosen by the seed so that half are of
  /// each.
  static OWLOntology withAssertions(int seed, Random random) {
    return seed % 2 == 0 ? linked(random) : mixedWithAssertions(random);
  }

  private static List<OWLAxiom> roleAssertions(Random random, int count) {
    List<OWLAxiom> axioms = new ArrayList<>();
    for (int i = count; i > 0; i--) {
      axioms.add(
          DF.getOWLObjectPropertyAssertionAxiom(
              ROLE, pick(random, INDIVIDUALS), pick(random, INDIVIDUALS)));
    }
    return axioms;
  }

  /// 2 to [#MAX_MIXED_DEFAULTS] defaults and 0 to 2 strict subclass axioms. Half the time, some
  /// of the defaults come from one defeasible `EquivalentClasses` or `DisjointClasses` axiom over
  /// two or three random concepts (docs/algorithms.md, Section 2), and a third of the time there
  /// is also a strict one.
  private static List<OWLAxiom> mixedAxioms(Random random) {
    List<OWLAxiom> axioms = new ArrayList<>();
    int defaults = 2 + random.nextInt(MAX_MIXED_DEFAULTS - 1);
    if (random.nextBoolean()) {
      // A DisjointClasses axiom over three classes gives three defaults, one for each pair.
      int classes = defaults >= 3 && random.nextBoolean() ? 3 : 2;
      axioms.add(naryClassAxiom(random, classes, Set.of(DEFEASIBLE)));
      defaults -= classes == 3 ? 3 : 1;
    }
    for (int i = defaults; i > 0; i--) {
      axioms.add(DF.getOWLSubClassOfAxiom(concept(random), concept(random), Set.of(DEFEASIBLE)));
    }
    for (int i = random.nextInt(3); i > 0; i--) {
      axioms.add(DF.getOWLSubClassOfAxiom(concept(random), concept(random)));
    }
    if (random.nextInt(3) == 0) {
      axioms.add(naryClassAxiom(random, 2, Set.of()));
    }
    return axioms;
  }

  /// `DisjointClasses` over `classes` random concepts, or, for two, `EquivalentClasses` half the
  /// time.
  private static OWLAxiom naryClassAxiom(
      Random random, int classes, Set<OWLAnnotation> annotations) {
    List<OWLClassExpression> operands = new ArrayList<>();
    for (int i = 0; i < classes; i++) {
      operands.add(concept(random));
    }
    return classes == 2 && random.nextBoolean()
        ? DF.getOWLEquivalentClassesAxiom(operands, annotations)
        : DF.getOWLDisjointClassesAxiom(operands, annotations);
  }

  private static OWLOntology create(List<OWLAxiom> axioms) {
    try {
      return OWLManager.createOWLOntologyManager().createOntology(axioms);
    } catch (OWLOntologyCreationException e) {
      throw new IllegalStateException(e);
    }
  }

  /// A random concept.
  static OWLClassExpression concept(Random random) {
    int kind = random.nextInt(20);
    if (kind < 10) {
      return classOrComplement(random);
    } else if (kind < 14) {
      return Concepts.and(List.of(classOrComplement(random), classOrComplement(random)));
    } else if (kind < 17) {
      return Concepts.or(List.of(classOrComplement(random), classOrComplement(random)));
    } else if (kind < 19) {
      return DF.getOWLObjectSomeValuesFrom(ROLE, classOrComplement(random));
    } else {
      return DF.getOWLObjectAllValuesFrom(ROLE, classOrComplement(random));
    }
  }

  /// A random knowledge base of either kind, chosen by the seed so that half are of each.
  static OWLOntology taxonomyOrMixed(int seed, Random random) {
    return seed % 2 == 0 ? taxonomy(random) : mixed(random);
  }

  /// A left side for a question about `kb`: an antecedent of one of its defaults, the
  /// intersection of two antecedents, which is often exceptional, or a random concept.
  static OWLClassExpression leftSide(Random random, KnowledgeBase kb) {
    List<Default> defaults = List.copyOf(kb.defaults());
    if (defaults.isEmpty()) {
      return concept(random);
    }
    return switch (random.nextInt(3)) {
      case 0 -> pick(random, defaults).antecedent();
      case 1 ->
          Concepts.and(
              List.of(pick(random, defaults).antecedent(), pick(random, defaults).antecedent()));
      default -> concept(random);
    };
  }

  /// A right side for a question about `kb`: a consequent of one of its defaults or a random
  /// concept.
  static OWLClassExpression rightSide(Random random, KnowledgeBase kb) {
    return random.nextBoolean() && !kb.defaults().isEmpty()
        ? pick(random, List.copyOf(kb.defaults())).consequent()
        : concept(random);
  }

  /// A random question about classes for `kb`, written as one axiom: `SubClassOf`, or
  /// `EquivalentClasses` or `DisjointClasses` of two classes, or `DisjointClasses` of three.
  static OWLAxiom classQuestion(Random random, KnowledgeBase kb) {
    OWLClassExpression first = leftSide(random, kb);
    OWLClassExpression second = rightSide(random, kb);
    return switch (random.nextInt(4)) {
      case 0 -> DF.getOWLSubClassOfAxiom(first, second);
      case 1 -> DF.getOWLEquivalentClassesAxiom(first, second);
      case 2 -> DF.getOWLDisjointClassesAxiom(first, second);
      default -> DF.getOWLDisjointClassesAxiom(first, second, concept(random));
    };
  }

  /// A random question about one of `individuals` for `kb`, written as one axiom: a class
  /// assertion, or a role assertion that links it to one of the individuals of
  /// [#mixedWithAssertions] and [#linked].
  static OWLAxiom individualQuestion(
      Random random, List<OWLNamedIndividual> individuals, KnowledgeBase kb) {
    OWLNamedIndividual subject = pick(random, individuals);
    return random.nextBoolean()
        ? DF.getOWLClassAssertionAxiom(rightSide(random, kb), subject)
        : DF.getOWLObjectPropertyAssertionAxiom(ROLE, subject, pick(random, INDIVIDUALS));
  }

  /// An axiom that always holds and mentions the role and every class these knowledge bases and
  /// their questions use: `∃r.(A ⊓ … ⊓ S) ⊑ owl:Thing`.
  static OWLAxiom mentioningEveryName() {
    List<OWLClass> all = new ArrayList<>(CLASSES);
    all.addAll(KINDS);
    all.addAll(PROPERTIES);
    return DF.getOWLSubClassOfAxiom(
        DF.getOWLObjectSomeValuesFrom(ROLE, DF.getOWLObjectIntersectionOf(all)), DF.getOWLThing());
  }

  /// One of the items, chosen at random.
  static <T> T pick(Random random, List<T> items) {
    return items.get(random.nextInt(items.size()));
  }

  private static OWLClassExpression classOrComplement(Random random) {
    OWLClass named = CLASSES.get(random.nextInt(CLASSES.size()));
    return random.nextBoolean() ? named : Concepts.not(named);
  }

  /// A random question that reaches beyond the individual asked about: `r value i` for one of
  /// the individuals of [#mixedWithAssertions] and [#linked], or `topObjectProperty some C`, or
  /// the complement of either. The first can involve the cluster of `i` as well as that of the
  /// individual asked about; the second involves every cluster.
  static OWLClassExpression aboutAnIndividual(Random random) {
    OWLClassExpression link =
        random.nextInt(3) == 0
            ? DF.getOWLObjectSomeValuesFrom(DF.getOWLTopObjectProperty(), classOrComplement(random))
            : DF.getOWLObjectHasValue(ROLE, pick(random, INDIVIDUALS));
    return random.nextBoolean() ? link : Concepts.not(link);
  }
}
