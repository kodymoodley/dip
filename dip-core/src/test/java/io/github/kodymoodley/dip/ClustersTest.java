package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;
import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.individual;
import static io.github.kodymoodley.dip.Owl.property;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLAxiom;

class ClustersTest {

  private static final Ranking NO_DEFAULTS = new Ranking("test", Set.of(), List.of(), List.of());

  private static final OWLAxiom A_IS_C = DF.getOWLClassAssertionAxiom(cls("C"), individual("a"));
  private static final OWLAxiom B_IS_C = DF.getOWLClassAssertionAxiom(cls("C"), individual("b"));
  private static final OWLAxiom A_KNOWS_B =
      DF.getOWLObjectPropertyAssertionAxiom(property("r"), individual("a"), individual("b"));

  @Test
  void individualsWithNoAssertionInCommonAreInSeparateClusters() {
    assertThat(Clusters.of(Set.of(A_IS_C, B_IS_C)))
        .containsExactlyInAnyOrder(Set.of(A_IS_C), Set.of(B_IS_C));
  }

  @Test
  void aRoleAssertionPutsTwoIndividualsInOneCluster() {
    assertThat(Clusters.of(Set.of(A_IS_C, B_IS_C, A_KNOWS_B)))
        .containsExactly(Set.of(A_IS_C, B_IS_C, A_KNOWS_B));
  }

  @Test
  void aNominalInAClassAssertionLinksTheIndividualsToo() {
    OWLAxiom aKnowsBByValue =
        DF.getOWLClassAssertionAxiom(
            DF.getOWLObjectHasValue(property("r"), individual("b")), individual("a"));
    assertThat(Clusters.of(Set.of(A_IS_C, B_IS_C, aKnowsBByValue))).hasSize(1);
  }

  @Test
  void anAnonymousIndividualLinksTheIndividualsItIsRelatedTo() {
    var someone = DF.getOWLAnonymousIndividual();
    OWLAxiom aKnowsSomeone =
        DF.getOWLObjectPropertyAssertionAxiom(property("r"), individual("a"), someone);
    OWLAxiom bKnowsSomeone =
        DF.getOWLObjectPropertyAssertionAxiom(property("r"), individual("b"), someone);
    assertThat(Clusters.of(Set.of(aKnowsSomeone, bKnowsSomeone))).hasSize(1);
  }

  @Test
  void withOnlyAssertionsLinkingIndividualsClustersCanBeUsed() {
    var ranking =
        new Ranking(
            "test",
            Set.of(sub(cls("A"), cls("B"))),
            List.of(List.of(new Default(cls("A"), cls("C")))),
            List.of());
    assertThat(Clusters.independent(ranking, Set.of(A_IS_C, A_KNOWS_B))).isTrue();
  }

  @Test
  void aNominalInAStrictAxiomCanLinkIndividuals() {
    var ranking =
        new Ranking(
            "test",
            Set.of(sub(DF.getOWLObjectOneOf(individual("a")), cls("C"))),
            List.of(),
            List.of());
    assertThat(Clusters.independent(ranking, Set.of(B_IS_C))).isFalse();
  }

  @Test
  void aNominalInADefaultCanLinkIndividuals() {
    var withNominal =
        new Default(cls("C"), DF.getOWLObjectHasValue(property("r"), individual("home")));
    var ranking = new Ranking("test", Set.of(), List.of(List.of(withNominal)), List.of());
    assertThat(Clusters.independent(ranking, Set.of(A_IS_C, B_IS_C))).isFalse();
  }

  @Test
  void theTopPropertyLinksEveryIndividual() {
    OWLAxiom viaTop =
        DF.getOWLClassAssertionAxiom(
            DF.getOWLObjectSomeValuesFrom(DF.getOWLTopObjectProperty(), cls("C")), individual("a"));
    assertThat(Clusters.independent(NO_DEFAULTS, Set.of(viaTop, B_IS_C))).isFalse();
  }

  @Test
  void aKeyCanLinkIndividuals() {
    var ranking =
        new Ranking(
            "test",
            Set.of(DF.getOWLHasKeyAxiom(cls("C"), Set.of(property("r")))),
            List.of(),
            List.of());
    assertThat(Clusters.independent(ranking, Set.of(A_IS_C, B_IS_C))).isFalse();
  }
}
