package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.NOTHING;
import static io.github.kodymoodley.dip.Owl.THING;
import static io.github.kodymoodley.dip.Owl.cls;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.reasoner.OWLReasoner;

class ConceptsTest {

  private static final OWLClass A = cls("A");
  private static final OWLClass B = cls("B");

  /// How many random concepts [#aSimplifiedConceptMeansTheSameAsTheConcept] checks.
  private static final int SAMPLES = 300;

  @Test
  void intersectionOfNoConceptsIsThing() {
    assertThat(Concepts.and(List.of())).isEqualTo(THING);
  }

  @Test
  void intersectionOfOneConceptIsThatConcept() {
    assertThat(Concepts.and(List.of(A))).isEqualTo(A);
  }

  @Test
  void intersectionOfARepeatedConceptIsThatConcept() {
    assertThat(Concepts.and(List.of(A, A))).isEqualTo(A);
  }

  @Test
  void intersectionOfTwoConcepts() {
    assertThat(Concepts.and(List.of(A, B))).isEqualTo(Owl.and(A, B));
  }

  @Test
  void unionOfNoConceptsIsNothing() {
    assertThat(Concepts.or(List.of())).isEqualTo(NOTHING);
  }

  @Test
  void unionOfOneConceptIsThatConcept() {
    assertThat(Concepts.or(List.of(A))).isEqualTo(A);
  }

  @Test
  void unionOfARepeatedConceptIsThatConcept() {
    assertThat(Concepts.or(List.of(A, A))).isEqualTo(A);
  }

  @Test
  void unionOfTwoConcepts() {
    assertThat(Concepts.or(List.of(A, B))).isEqualTo(Owl.or(A, B));
  }

  @Test
  void complement() {
    assertThat(Concepts.not(A)).isEqualTo(Owl.not(A));
  }

  @Test
  void aUnionOfConceptsThatAreNothingIsNothing() {
    assertThat(Concepts.simplified(Owl.or(NOTHING, Owl.not(THING)))).isEqualTo(NOTHING);
  }

  @Test
  void thingIsDroppedFromIntersectionsAndNothingFromUnions() {
    assertThat(Concepts.simplified(Owl.and(A, THING))).isEqualTo(A);
    assertThat(Concepts.simplified(Owl.or(A, NOTHING))).isEqualTo(A);
  }

  @Test
  void anIntersectionWithNothingIsNothingAndAUnionWithThingIsThing() {
    assertThat(Concepts.simplified(Owl.and(A, NOTHING))).isEqualTo(NOTHING);
    assertThat(Concepts.simplified(Owl.or(A, THING))).isEqualTo(THING);
  }

  @Test
  void restrictionsThatTheirFillerDecidesAreSimplified() {
    var r = Owl.property("r");
    var df = Owl.DF;
    assertThat(Concepts.simplified(df.getOWLObjectSomeValuesFrom(r, Owl.or(NOTHING, NOTHING))))
        .isEqualTo(NOTHING);
    assertThat(Concepts.simplified(df.getOWLObjectAllValuesFrom(r, Owl.not(NOTHING))))
        .isEqualTo(THING);
    assertThat(Concepts.simplified(df.getOWLObjectMinCardinality(0, r, A))).isEqualTo(THING);
    assertThat(Concepts.simplified(df.getOWLObjectMinCardinality(2, r, NOTHING)))
        .isEqualTo(NOTHING);
    assertThat(Concepts.simplified(df.getOWLObjectMaxCardinality(1, r, NOTHING))).isEqualTo(THING);
    assertThat(Concepts.simplified(df.getOWLObjectExactCardinality(1, r, NOTHING)))
        .isEqualTo(NOTHING);
  }

  @Test
  void cardinalityRestrictionsWithAnOrdinaryFillerAreKept() {
    var r = Owl.property("r");
    var df = Owl.DF;
    List<OWLClassExpression> kept =
        List.of(
            df.getOWLObjectMinCardinality(2, r, A),
            df.getOWLObjectMaxCardinality(1, r, A),
            df.getOWLObjectExactCardinality(1, r, A));
    for (OWLClassExpression concept : kept) {
      assertThat(Concepts.simplified(concept)).as("%s", concept).isEqualTo(concept);
    }
    assertThat(Concepts.simplified(df.getOWLObjectExactCardinality(0, r, NOTHING)))
        .isEqualTo(THING);
  }

  @Test
  void simplificationReachesIntoTheFillerOfEveryRestriction() {
    var r = Owl.property("r");
    var df = Owl.DF;
    OWLClassExpression withThing = Owl.and(A, THING);
    assertThat(Concepts.simplified(df.getOWLObjectSomeValuesFrom(r, withThing)))
        .isEqualTo(df.getOWLObjectSomeValuesFrom(r, A));
    assertThat(Concepts.simplified(df.getOWLObjectAllValuesFrom(r, withThing)))
        .isEqualTo(df.getOWLObjectAllValuesFrom(r, A));
    assertThat(Concepts.simplified(df.getOWLObjectMinCardinality(2, r, withThing)))
        .isEqualTo(df.getOWLObjectMinCardinality(2, r, A));
    assertThat(Concepts.simplified(df.getOWLObjectMaxCardinality(1, r, withThing)))
        .isEqualTo(df.getOWLObjectMaxCardinality(1, r, A));
    assertThat(Concepts.simplified(df.getOWLObjectExactCardinality(1, r, withThing)))
        .isEqualTo(df.getOWLObjectExactCardinality(1, r, A));
  }

  /// Checks the simplification against HermiT on random concepts: the simplified concept and the
  /// original must have the same instances. HermiT itself crashes on some of the originals (the
  /// reason the simplification exists, docs/algorithms.md, Section 9); those are skipped, and most
  /// of the concepts must still be checked.
  @Test
  void aSimplifiedConceptMeansTheSameAsTheConcept() throws OWLOntologyCreationException {
    var random = new Random(42);
    OWLReasoner hermit =
        new ReasonerFactory()
            .createReasoner(OWLManager.createOWLOntologyManager().createOntology());
    int checked = 0;
    try {
      for (int i = 0; i < SAMPLES; i++) {
        OWLClassExpression concept = randomConcept(random, 3);
        OWLClassExpression simple = Concepts.simplified(concept);
        try {
          boolean same =
              !hermit.isSatisfiable(Owl.and(concept, Owl.not(simple)))
                  && !hermit.isSatisfiable(Owl.and(simple, Owl.not(concept)));
          assertThat(same).as("%s simplified to %s", concept, simple).isTrue();
          checked++;
        } catch (RuntimeException hermitCrashed) {
          // Not a question this test can ask; see the doc comment.
        }
      }
    } finally {
      hermit.dispose();
    }
    assertThat(checked).isGreaterThan(SAMPLES / 2);
  }

  /// A random concept over A, B, ⊤ and ⊥ and the role r, with every constructor that
  /// [Concepts#simplified] handles, at most `depth` levels deep.
  private static OWLClassExpression randomConcept(Random random, int depth) {
    var df = Owl.DF;
    var r = Owl.property("r");
    List<OWLClassExpression> atoms = List.of(A, B, THING, NOTHING);
    if (depth == 0) {
      return atoms.get(random.nextInt(atoms.size()));
    }
    OWLClassExpression one = randomConcept(random, depth - 1);
    int n = random.nextInt(3);
    return switch (random.nextInt(9)) {
      case 0 -> atoms.get(random.nextInt(atoms.size()));
      case 1 -> Owl.and(one, randomConcept(random, depth - 1));
      case 2 -> Owl.or(one, randomConcept(random, depth - 1));
      case 3 -> Owl.not(one);
      case 4 -> df.getOWLObjectSomeValuesFrom(r, one);
      case 5 -> df.getOWLObjectAllValuesFrom(r, one);
      case 6 -> df.getOWLObjectMinCardinality(n, r, one);
      case 7 -> df.getOWLObjectMaxCardinality(n, r, one);
      default -> df.getOWLObjectExactCardinality(n, r, one);
    };
  }

  @Test
  void conceptsWithoutThingOrNothingAreLeftAsTheyAre() {
    var concept = Owl.and(A, Owl.or(B, Owl.some(Owl.property("r"), Owl.not(A))));
    assertThat(Concepts.simplified(concept)).isEqualTo(concept);
  }

  @Test
  void simplifyingReachesInsideRestrictions() {
    var r = Owl.property("r");
    assertThat(Concepts.simplified(Owl.some(r, Owl.and(A, THING)))).isEqualTo(Owl.some(r, A));
  }
}
