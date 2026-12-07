package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLAnnotation;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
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

  /// Kinds and properties for [#taxonomy].
  private static final List<OWLClass> KINDS = List.of(Owl.cls("K0"), Owl.cls("K1"), Owl.cls("K2"));

  private static final List<OWLClass> PROPERTIES =
      List.of(Owl.cls("P"), Owl.cls("Q"), Owl.cls("R"), Owl.cls("S"));

  /// The most defaults [#mixed] makes. Kept small because the reference reasoner tries every
  /// subset of the defaults.
  private static final int MAX_MIXED_DEFAULTS = 5;

  private RandomKnowledgeBases() {}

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

  /// An ontology with 2 to [#MAX_MIXED_DEFAULTS] defaults and 0 to 2 strict subclass axioms.
  static OWLOntology mixed(Random random) {
    List<OWLAxiom> axioms = new ArrayList<>();
    for (int i = 2 + random.nextInt(MAX_MIXED_DEFAULTS - 1); i > 0; i--) {
      axioms.add(DF.getOWLSubClassOfAxiom(concept(random), concept(random), Set.of(DEFEASIBLE)));
    }
    for (int i = random.nextInt(3); i > 0; i--) {
      axioms.add(DF.getOWLSubClassOfAxiom(concept(random), concept(random)));
    }
    return create(axioms);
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
    List<Default> defaults = kb.defaults();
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
        ? pick(random, kb.defaults()).consequent()
        : concept(random);
  }

  private static Default pick(Random random, List<Default> defaults) {
    return defaults.get(random.nextInt(defaults.size()));
  }

  private static OWLClassExpression classOrComplement(Random random) {
    OWLClass named = CLASSES.get(random.nextInt(CLASSES.size()));
    return random.nextBoolean() ? named : Concepts.not(named);
  }
}
