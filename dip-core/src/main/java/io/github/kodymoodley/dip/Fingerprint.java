package io.github.kodymoodley.dip;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.util.SimpleRenderer;

/// A short text that identifies the part of a knowledge base that its ranking depends on: the
/// strict axioms and the defaults (docs/ranking-format.md). Two knowledge bases with the same
/// strict axioms and defaults have the same fingerprint, whatever the order of their axioms and
/// whatever their assertions. Annotations play no part, because [KnowledgeBase] removes them.
///
/// Stateless and safe to use from any thread.
final class Fingerprint {

  private Fingerprint() {}

  /// `sha256:` followed by the SHA-256 hash, in lowercase hexadecimal, of the lines `strict X`
  /// for each strict axiom X and `default C SubClassOf D` for each default, written in OWLAPI's
  /// simple functional-style rendering, sorted, and joined with line breaks. The rendering uses
  /// full IRIs except for the standard `owl:`, `rdf:`, `rdfs:`, `xsd:` and `xml:` names. Line
  /// breaks and backslashes inside an axiom, which only literals can hold, are written as `\n`,
  /// `\r` and `\\`, so that each axiom stays on one line.
  static String of(KnowledgeBase knowledgeBase) {
    // An explicit renderer, not toString: a program such as Protégé can change the renderer
    // that toString uses, which would change the fingerprint.
    var renderer = new SimpleRenderer();
    List<String> lines = new ArrayList<>();
    for (OWLAxiom axiom : knowledgeBase.strictAxioms()) {
      lines.add("strict " + oneLine(renderer.render(axiom)));
    }
    for (Default d : knowledgeBase.defaults()) {
      lines.add("default " + oneLine(renderer.render(d.asSubClassOf())));
    }
    return hashOf(lines);
  }

  /// `sha256:` followed by the SHA-256 hash of the lines, sorted and joined with line breaks.
  private static String hashOf(List<String> lines) {
    List<String> sorted = new ArrayList<>(lines);
    sorted.sort(Comparator.naturalOrder());
    byte[] text = String.join("\n", sorted).getBytes(StandardCharsets.UTF_8);
    return "sha256:" + HexFormat.of().formatHex(sha256().digest(text));
  }

  /// `sha256:` followed by the SHA-256 hash of the lines `R C SubClassOf D` for each default
  /// `C ⊑~ D` of the ranking, where R is its rank or `infinite`, written as in [#of], sorted, and
  /// joined with line breaks. A saved ranking holds it so that a rank changed by hand is
  /// noticed (docs/ranking-format.md). It protects against mistakes, not against someone who
  /// changes the ranks on purpose and works out a new hash.
  static String ofRanks(Ranking ranking) {
    var renderer = new SimpleRenderer();
    List<String> lines = new ArrayList<>();
    for (int i = 0; i <= ranking.highestRank(); i++) {
      for (Default d : ranking.ranks().get(i)) {
        lines.add(i + " " + oneLine(renderer.render(d.asSubClassOf())));
      }
    }
    for (Default d : ranking.infiniteRank()) {
      lines.add("infinite " + oneLine(renderer.render(d.asSubClassOf())));
    }
    return hashOf(lines);
  }

  /// The rendering with line breaks and backslashes escaped, so that it is one line.
  static String oneLine(String rendering) {
    return rendering.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
  }

  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      // Every Java platform must provide SHA-256 (MessageDigest documentation).
      throw new IllegalStateException("This Java platform has no SHA-256", e);
    }
  }
}
