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
}
