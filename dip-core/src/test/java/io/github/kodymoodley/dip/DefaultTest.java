package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.not;
import static io.github.kodymoodley.dip.Owl.or;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLClass;

class DefaultTest {

  private static final OWLClass BIRD = cls("Bird");
  private static final OWLClass FLIES = cls("Flies");

  @Test
  void materialisationIsNotAntecedentOrConsequent() {
    assertThat(new Default(BIRD, FLIES).materialisation()).isEqualTo(or(not(BIRD), FLIES));
  }

  @Test
  void strictCounterpartIsTheSubClassAxiom() {
    assertThat(new Default(BIRD, FLIES).asSubClassOf()).isEqualTo(sub(BIRD, FLIES));
  }

  @Test
  void defaultsWithEqualClassExpressionsAreEqual() {
    assertThat(new Default(BIRD, FLIES)).isEqualTo(new Default(cls("Bird"), cls("Flies")));
  }

  @Test
  @SuppressWarnings("NullAway") // passes null on purpose
  void nullAntecedentIsRejected() {
    assertThatNullPointerException().isThrownBy(() -> new Default(null, FLIES));
  }

  @Test
  @SuppressWarnings("NullAway") // passes null on purpose
  void nullConsequentIsRejected() {
    assertThatNullPointerException().isThrownBy(() -> new Default(BIRD, null));
  }

  @Test
  void disjointClassesGiveTheirUnionUsuallyOutsideTheirIntersection() {
    assertThat(Default.forDisjointClasses(cls("A"), cls("B")))
        .isEqualTo(new Default(or(cls("A"), cls("B")), not(Owl.and(cls("A"), cls("B")))));
  }

  @Test
  void equivalentClassesGiveTheirUnionUsuallyInTheirIntersection() {
    assertThat(Default.forEquivalentClasses(List.of(cls("A"), cls("B"), cls("C"))))
        .isEqualTo(
            new Default(or(cls("A"), cls("B"), cls("C")), Owl.and(cls("A"), cls("B"), cls("C"))));
  }

  /// OWLAPI keeps `EquivalentClasses(Bird Bird)` as an axiom with the one class Bird.
  @Test
  void equivalenceOfOneClassIsTheDefaultThatAlwaysHolds() {
    assertThat(Default.forEquivalentClasses(List.of(BIRD))).isEqualTo(new Default(BIRD, BIRD));
  }

  @Test
  void equivalenceOfNoClassesIsRejected() {
    assertThatIllegalArgumentException().isThrownBy(() -> Default.forEquivalentClasses(List.of()));
  }

  @Test
  void aDisjointClassesAxiomGivesOneDefaultForEachPairOnce() {
    OWLClass penguin = cls("Penguin");
    assertThat(
            Default.forClassAxiom(Owl.DF.getOWLDisjointClassesAxiom(BIRD, FLIES, penguin))
                .orElseThrow())
        .containsExactlyInAnyOrder(
            Default.forDisjointClasses(BIRD, FLIES),
            Default.forDisjointClasses(BIRD, penguin),
            Default.forDisjointClasses(FLIES, penguin));
  }

  @Test
  void aSubClassOfAxiomGivesItsDefault() {
    assertThat(Default.forClassAxiom(sub(BIRD, FLIES)).orElseThrow())
        .containsExactly(new Default(BIRD, FLIES));
  }

  @Test
  void anAxiomThatIsNotAClassAxiomGivesNoDefaults() {
    assertThat(
            Default.forClassAxiom(Owl.DF.getOWLClassAssertionAxiom(BIRD, Owl.individual("tweety"))))
        .isEmpty();
  }
}
