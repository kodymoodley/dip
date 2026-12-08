package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// How the command line reads and writes names when two entities have the same short name: two
/// classes named Bird, one with the declared prefix `a:`, one with `b:`, and a third Bird whose
/// namespace has no prefix.
class NamesTest {

  private static final String ONTOLOGY =
      """
      Prefix(:=<urn:test#>)
      Prefix(a:=<urn:a#>)
      Prefix(b:=<urn:b#>)
      Prefix(dip:=<http://cair.org.za/>)
      Ontology(<urn:test>
      SubClassOf(Annotation(dip:defeasible "true") a:Bird :Flies)
      SubClassOf(b:Bird ObjectComplementOf(:Flies))
      SubClassOf(<urn:c#Bird> :Animal)
      ClassAssertion(a:Bird a:tweety)
      ClassAssertion(b:Bird b:tweety)
      )
      """;

  @TempDir Path folder;
  private Path ontology;

  @BeforeEach
  void writeOntology() throws IOException {
    ontology = Files.writeString(folder.resolve("birds.ofn"), ONTOLOGY);
  }

  @Test
  void aShortNameOfMoreThanOneClassIsRefusedWithTheWaysToWriteEach() {
    var result = Dip.run("entails", ontology.toString(), "Bird SubClassOf Flies");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .isEqualTo(
            "dip: The name Bird belongs to more than one class: <urn:c#Bird>, a:Bird, b:Bird."
                + " Write one of these instead.\n");
  }

  @Test
  void aPrefixedNameChoosesOneClass() {
    var a = Dip.run("entails", ontology.toString(), "a:Bird SubClassOf Flies", "-c", "rational");
    var b = Dip.run("entails", ontology.toString(), "b:Bird SubClassOf Flies", "-c", "rational");
    assertThat(a.out()).isEqualTo("a:Bird SubClassOf Flies\n  strict    no\n  rational  yes\n");
    assertThat(b.out()).isEqualTo("b:Bird SubClassOf Flies\n  strict    no\n  rational  no\n");
  }

  @Test
  void aFullIriChoosesOneClassAndIsWrittenAsOneWhenNoPrefixFits() {
    var result =
        Dip.run("entails", ontology.toString(), "<urn:c#Bird> SubClassOf Animal", "-c", "rational");
    assertThat(result.out()).startsWith("<urn:c#Bird> SubClassOf Animal\n");
    assertThat(result.out()).contains("strict    yes");
  }

  @Test
  void theRankingWritesAmbiguousNamesSoThatTheyCanBeReadBack() {
    assertThat(Dip.run("rank", ontology.toString()).out())
        .isEqualTo("Consistent: yes\nRank 0:\n  a:Bird SubClassOf Flies\n");
  }

  @Test
  void aShortNameOfMoreThanOneIndividualIsRefused() {
    var result = Dip.run("instance", ontology.toString(), "tweety", "Flies");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("The name tweety belongs to more than one named individual");
    assertThat(Dip.run("instance", ontology.toString(), "b:tweety", "Flies").out())
        .startsWith("b:tweety Type Flies\n");
  }

  /// A short name that Manchester syntax cannot read, such as `Wing_(bird)`, is written as a
  /// prefixed name or a full IRI, so the output can be typed back in.
  @Test
  void aShortNameThatCannotBeTypedBackIsWrittenAnotherWay() throws IOException {
    Path odd =
        Files.writeString(
            folder.resolve("odd.ofn"),
            """
            Prefix(:=<urn:test#>)
            Prefix(w:=<urn:wiki/>)
            Prefix(dip:=<http://cair.org.za/>)
            Ontology(<urn:test>
            SubClassOf(Annotation(dip:defeasible "true") :Bird <urn:wiki/Wing_(bird)>)
            SubClassOf(Annotation(dip:defeasible "true") :Bird <urn:other#and>)
            )
            """);
    String out = Dip.run("rank", odd.toString()).out();
    assertThat(out).contains("Bird SubClassOf <urn:wiki/Wing_(bird)>");
    assertThat(out).contains("Bird SubClassOf <urn:other#and>");
    var typedBack =
        Dip.run(
            "entails", odd.toString(), "Bird SubClassOf <urn:wiki/Wing_(bird)>", "-c", "rational");
    assertThat(typedBack.out()).contains("rational  yes");
  }
}
