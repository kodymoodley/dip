package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.ontology;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLAxiom;

class FingerprintTest {

  private static final KnowledgeBase PENGUINS =
      KnowledgeBase.from(
          ontology(
              """
              SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
              SubClassOf(:Penguin :Bird)
              SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
              """));

  @Test
  void aStrictAxiomThatBecomesADefaultChangesTheFingerprint() {
    var strict = new KnowledgeBase(Set.of(sub(cls("A"), cls("B"))), List.of(), Set.of());
    var defeasible =
        new KnowledgeBase(Set.of(), List.of(new Default(cls("A"), cls("B"))), Set.of());
    assertThat(Fingerprint.of(strict)).isNotEqualTo(Fingerprint.of(defeasible));
  }

  @Test
  void annotationsAssertionsAndOrderDoNotChangeTheFingerprint() {
    var reordered =
        KnowledgeBase.from(
            ontology(
                """
                Declaration(Class(:Bird))
                SubClassOf(Annotation(rdfs:comment "penguins are birds") :Penguin :Bird)
                SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
                SubClassOf(Annotation(dip:defeasible "1") :Bird :Flies)
                ClassAssertion(:Penguin :tweety)
                """));
    assertThat(Fingerprint.of(reordered)).isEqualTo(Fingerprint.of(PENGUINS));
  }

  @Test
  void theFingerprintIsAHexadecimalSha256Hash() {
    assertThat(Fingerprint.of(PENGUINS)).matches("sha256:[0-9a-f]{64}");
  }

  @Test
  void theOrderOfTheAxiomsDoesNotChangeTheFingerprint() {
    var ab = sub(cls("A"), cls("B"));
    var bc = sub(cls("B"), cls("C"));
    var first = new Default(cls("A"), cls("C"));
    var second = new Default(cls("B"), cls("D"));
    var oneOrder = new KnowledgeBase(orderedSet(ab, bc), List.of(first, second), Set.of());
    var otherOrder = new KnowledgeBase(orderedSet(bc, ab), List.of(second, first), Set.of());
    assertThat(Fingerprint.of(oneOrder)).isEqualTo(Fingerprint.of(otherOrder));
  }

  private static Set<OWLAxiom> orderedSet(OWLAxiom... axioms) {
    return new LinkedHashSet<>(List.of(axioms));
  }
}
