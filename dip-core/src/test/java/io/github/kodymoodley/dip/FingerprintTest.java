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

  @Test
  void aStrictAxiomThatBecomesADefaultChangesTheFingerprint() {
    var strict = KnowledgeBase.of(Set.of(sub(cls("A"), cls("B"))), List.of(), Set.of());
    var defeasible = KnowledgeBase.of(Set.of(), List.of(new Default(cls("A"), cls("B"))), Set.of());
    assertThat(Fingerprint.of(strict)).isNotEqualTo(Fingerprint.of(defeasible));
  }

  @Test
  void annotationsAndDeclarationsDoNotChangeTheFingerprint() {
    var annotated =
        KnowledgeBase.from(
            ontology(
                """
                Declaration(Class(:Bird))
                SubClassOf(Annotation(rdfs:comment "penguins are birds") :Penguin :Bird)
                SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
                SubClassOf(Annotation(dip:defeasible "1") :Bird :Flies)
                """));
    assertThat(Fingerprint.of(annotated)).isEqualTo(Fingerprint.of(KnowledgeBases.PENGUINS));
  }

  @Test
  void assertionsDoNotChangeTheFingerprint() {
    var penguins = KnowledgeBases.PENGUINS;
    var withTweety =
        KnowledgeBase.of(
            penguins.strictAxioms(),
            penguins.defaults(),
            Set.of(Owl.DF.getOWLClassAssertionAxiom(cls("Penguin"), Owl.individual("tweety"))));
    assertThat(Fingerprint.of(withTweety)).isEqualTo(Fingerprint.of(penguins));
  }

  /// Saved rankings depend on the exact text that is hashed (docs/ranking-format.md). If this
  /// value changes, for example after an OWLAPI upgrade, every saved ranking stops matching and
  /// its knowledge base is ranked again; that change should be made on purpose.
  @Test
  void theFingerprintOfAKnownKnowledgeBaseStaysTheSame() {
    assertThat(Fingerprint.of(KnowledgeBases.PENGUINS))
        .isEqualTo("sha256:028c0a1eb8008ce88fc3ffefe1043594263fe46e406725c4d29c0b9022187a37");
  }

  /// Each axiom stays on one line of the hashed text, even when a literal in it holds a line
  /// break, so the lines cannot be confused. OWLAPI's renderer already escapes quotes in
  /// literals; this escapes line breaks and backslashes as well.
  @Test
  void lineBreaksAndBackslashesInAnAxiomAreEscaped() {
    assertThat(Fingerprint.oneLine("a\nb\rc\\d")).isEqualTo("a\\nb\\rc\\\\d");
  }

  @Test
  void theFingerprintIsAHexadecimalSha256Hash() {
    assertThat(Fingerprint.of(KnowledgeBases.PENGUINS)).matches("sha256:[0-9a-f]{64}");
  }

  @Test
  void theOrderOfTheAxiomsDoesNotChangeTheFingerprint() {
    var ab = sub(cls("A"), cls("B"));
    var bc = sub(cls("B"), cls("C"));
    var first = new Default(cls("A"), cls("C"));
    var second = new Default(cls("B"), cls("D"));
    var oneOrder = KnowledgeBase.of(orderedSet(ab, bc), List.of(first, second), Set.of());
    var otherOrder = KnowledgeBase.of(orderedSet(bc, ab), List.of(second, first), Set.of());
    assertThat(Fingerprint.of(oneOrder)).isEqualTo(Fingerprint.of(otherOrder));
  }

  private static Set<OWLAxiom> orderedSet(OWLAxiom... axioms) {
    return new LinkedHashSet<>(List.of(axioms));
  }
}
