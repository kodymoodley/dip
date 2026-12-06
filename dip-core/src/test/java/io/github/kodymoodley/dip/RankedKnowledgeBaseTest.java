package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.DF;
import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.individual;
import static io.github.kodymoodley.dip.Owl.ontology;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.model.OWLClass;

class RankedKnowledgeBaseTest {

  private static final CheckedReasonerFactory HERMIT =
      CheckedReasonerFactory.check(new ReasonerFactory());

  private static final OWLClass BIRD = cls("Bird");
  private static final OWLClass PENGUIN = cls("Penguin");
  private static final OWLClass FLIES = cls("Flies");
  private static final Default BIRDS_FLY = new Default(BIRD, FLIES);
  private static final Default PENGUINS_DO_NOT_FLY = new Default(PENGUIN, Owl.not(FLIES));

  /// Birds usually fly, penguins are birds, and penguins usually do not fly.
  private static final KnowledgeBase PENGUINS =
      KnowledgeBase.from(
          ontology(
              """
              SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
              SubClassOf(:Penguin :Bird)
              SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
              """));

  @Test
  void withNoDefaultsThereAreNoRanks() {
    var kb = new KnowledgeBase(Set.of(sub(PENGUIN, BIRD)), List.of(), Set.of());
    try (var ranked = RankedKnowledgeBase.of(kb, HERMIT)) {
      assertThat(ranked.ranking().ranks()).isEmpty();
      assertThat(ranked.ranking().infiniteRank()).isEmpty();
    }
  }

  @Test
  void anExceptionalDefaultGoesOneRankHigher() {
    try (var ranked = RankedKnowledgeBase.of(PENGUINS, HERMIT)) {
      assertThat(ranked.ranking().ranks())
          .containsExactly(List.of(BIRDS_FLY), List.of(PENGUINS_DO_NOT_FLY));
    }
  }

  @Test
  void theRankOfAConceptIsTheFirstRankThatFitsIt() {
    try (var ranked = RankedKnowledgeBase.of(PENGUINS, HERMIT)) {
      assertThat(ranked.rankOf(BIRD)).isEqualTo(new Rank.Finite(0));
      assertThat(ranked.rankOf(PENGUIN)).isEqualTo(new Rank.Finite(1));
    }
  }

  @Test
  void aConceptThatNoRankFitsHasRankOneAboveTheHighest() {
    // Penguins are strictly flightless, so they conflict with rank 0 through a strict axiom only.
    var kb =
        new KnowledgeBase(
            Set.of(sub(PENGUIN, Owl.and(BIRD, Owl.not(FLIES)))), List.of(BIRDS_FLY), Set.of());
    try (var ranked = RankedKnowledgeBase.of(kb, HERMIT)) {
      assertThat(ranked.ranking().highestRank()).isZero();
      assertThat(ranked.rankOf(PENGUIN)).isEqualTo(new Rank.Finite(1));
    }
  }

  @Test
  void anUnsatisfiableConceptHasInfiniteRank() {
    try (var ranked = RankedKnowledgeBase.of(PENGUINS, HERMIT)) {
      assertThat(ranked.rankOf(Owl.and(BIRD, Owl.not(BIRD)))).isEqualTo(new Rank.Infinite());
    }
  }

  @Test
  void aDefaultWhoseAntecedentCannotHaveInstancesHasInfiniteRankAndBecomesStrict() {
    // A typical A is a B and is not a B, so no model has an A.
    var aIsB = new Default(cls("A"), cls("B"));
    var aIsNotB = new Default(cls("A"), Owl.not(cls("B")));
    var kb = new KnowledgeBase(Set.of(), List.of(aIsB, aIsNotB, BIRDS_FLY), Set.of());
    try (var ranked = RankedKnowledgeBase.of(kb, HERMIT)) {
      assertThat(ranked.ranking().infiniteRank()).containsExactly(aIsB, aIsNotB);
      assertThat(ranked.ranking().ranks()).containsExactly(List.of(BIRDS_FLY));
      assertThat(ranked.ranking().strictAxioms())
          .containsExactly(aIsB.asSubClassOf(), aIsNotB.asSubClassOf());
      assertThat(ranked.rankOf(cls("A"))).isEqualTo(new Rank.Infinite());
    }
  }

  @Test
  void defaultsFitAConceptTheyDoNotContradict() {
    try (var ranked = RankedKnowledgeBase.of(PENGUINS, HERMIT)) {
      assertThat(ranked.fits(List.of(BIRDS_FLY), BIRD)).isTrue();
      assertThat(ranked.fits(List.of(BIRDS_FLY, PENGUINS_DO_NOT_FLY), PENGUIN)).isFalse();
    }
  }

  @Test
  void aKnowledgeBaseWithAConsistentTBoxAndNoAssertionsIsConsistent() {
    try (var ranked = RankedKnowledgeBase.of(PENGUINS, HERMIT)) {
      assertThat(ranked.isConsistent()).isTrue();
    }
  }

  @Test
  void anInconsistentTBoxMakesTheKnowledgeBaseInconsistent() {
    var kb =
        new KnowledgeBase(
            Set.of(sub(Owl.THING, BIRD), sub(BIRD, Owl.NOTHING)), List.of(BIRDS_FLY), Set.of());
    try (var ranked = RankedKnowledgeBase.of(kb, HERMIT)) {
      assertThat(ranked.isConsistent()).isFalse();
    }
  }

  @Test
  void assertionsThatContradictTheStrictAxiomsMakeTheKnowledgeBaseInconsistent() {
    var kb =
        new KnowledgeBase(
            PENGUINS.strictAxioms(),
            PENGUINS.defaults(),
            Set.of(
                DF.getOWLClassAssertionAxiom(PENGUIN, individual("tweety")),
                DF.getOWLClassAssertionAxiom(Owl.not(BIRD), individual("tweety"))));
    try (var ranked = RankedKnowledgeBase.of(kb, HERMIT)) {
      assertThat(ranked.isConsistent()).isFalse();
    }
  }

  @Test
  void assertionsThatOnlyContradictADefaultKeepTheKnowledgeBaseConsistent() {
    var kb =
        new KnowledgeBase(
            PENGUINS.strictAxioms(),
            PENGUINS.defaults(),
            Set.of(
                DF.getOWLClassAssertionAxiom(BIRD, individual("tweety")),
                DF.getOWLClassAssertionAxiom(Owl.not(FLIES), individual("tweety"))));
    try (var ranked = RankedKnowledgeBase.of(kb, HERMIT)) {
      assertThat(ranked.isConsistent()).isTrue();
    }
  }

  @Test
  void closeDisposesOfEveryReasonerTheRankingCreated() {
    var recording = new RecordingHermitFactory();
    var factory = CheckedReasonerFactory.check(recording);
    var aIsB = new Default(cls("A"), cls("B"));
    var aIsNotB = new Default(cls("A"), Owl.not(cls("B")));
    // Two passes of the outer loop and one check of the assertions.
    var kb =
        new KnowledgeBase(
            Set.of(),
            List.of(aIsB, aIsNotB, BIRDS_FLY),
            Set.of(DF.getOWLClassAssertionAxiom(BIRD, individual("tweety"))));
    RankedKnowledgeBase.of(kb, factory).close();
    assertThat(recording.disposed).isEqualTo(recording.created);
  }
}
