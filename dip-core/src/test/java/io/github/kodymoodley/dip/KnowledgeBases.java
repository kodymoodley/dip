package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.ontology;

import java.util.List;
import java.util.Set;

/// Small knowledge bases that several test classes use.
final class KnowledgeBases {

  /// Birds usually fly, penguins are birds, and penguins usually do not fly. Rank 0 holds
  /// `Bird ⊑~ Flies` and rank 1 holds `Penguin ⊑~ ¬Flies`.
  static final KnowledgeBase PENGUINS =
      KnowledgeBase.from(
          ontology(
              """
              SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
              SubClassOf(:Penguin :Bird)
              SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
              """));

  /// `C ⊑~ ∃r.A`, `A ⊑~ B` and `A ⊑~ ¬B`. The first pass of the ranking finds that the two
  /// defaults about A have infinite rank. Only once they are strict, so that A has no instances,
  /// does `C ⊑~ ∃r.A` get infinite rank too, in the second pass. So the defaults of infinite rank
  /// are found in an order different from that of the knowledge base.
  static final KnowledgeBase INFINITE_IN_TWO_PASSES =
      new KnowledgeBase(
          Set.of(),
          List.of(
              new Default(cls("C"), Owl.some(Owl.property("r"), cls("A"))),
              new Default(cls("A"), cls("B")),
              new Default(cls("A"), Owl.not(cls("B")))),
          Set.of());

  private KnowledgeBases() {}
}
