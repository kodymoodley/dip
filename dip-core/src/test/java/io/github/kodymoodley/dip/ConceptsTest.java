package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.NOTHING;
import static io.github.kodymoodley.dip.Owl.THING;
import static io.github.kodymoodley.dip.Owl.cls;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLClass;

class ConceptsTest {

  private static final OWLClass A = cls("A");
  private static final OWLClass B = cls("B");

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
