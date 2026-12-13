package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RankCommandTest {

  @TempDir Path folder;

  @Test
  void theRankingIsShownRankByRank() {
    var result = Dip.run("rank", Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS).toString());
    assertThat(result.status()).isZero();
    assertThat(result.out())
        .isEqualTo(
            """
            Consistent: yes
            Rank 0:
              Bird SubClassOf Flies
              Bird SubClassOf HasWings
            Rank 1:
              Penguin SubClassOf not (Flies)
            """);
  }

  @Test
  void defaultsOfInfiniteRankAreShownLast() {
    Path ontology =
        Dip.ontology(
            folder,
            "infinite.ofn",
            """
            SubClassOf(Annotation(dip:defeasible "true") :A :B)
            SubClassOf(Annotation(dip:defeasible "true") :A ObjectComplementOf(:B))
            SubClassOf(Annotation(dip:defeasible "true") :C :D)
            """);
    assertThat(Dip.run("rank", ontology.toString()).out())
        .isEqualTo(
            """
            Consistent: yes
            Rank 0:
              C SubClassOf D
            Infinite rank:
              A SubClassOf B
              A SubClassOf not (B)
            """);
  }

  @Test
  void anOntologyWithoutDefaultsHasNone() {
    Path ontology = Dip.ontology(folder, "strict.ofn", "SubClassOf(:Penguin :Bird)\n");
    assertThat(Dip.run("rank", ontology.toString()).out())
        .isEqualTo("Consistent: yes\nNo defaults.\n");
  }

  @Test
  void anInconsistentOntologyIsReportedAsAnAnswer() {
    Path ontology =
        Dip.ontology(
            folder,
            "inconsistent.ofn",
            """
            SubClassOf(:Penguin :Bird)
            ClassAssertion(:Penguin :tweety)
            ClassAssertion(ObjectComplementOf(:Bird) :tweety)
            """);
    var result = Dip.run("rank", ontology.toString());
    assertThat(result.status()).isZero();
    assertThat(result.out()).startsWith("Consistent: no\n");
  }

  @Test
  void aDefeasibleAxiomOfAnUnsupportedTypeIsReported() {
    Path ontology =
        Dip.ontology(
            folder,
            "domain.ofn",
            "ObjectPropertyDomain(Annotation(dip:defeasible \"true\") :eats :Animal)\n");
    var result = Dip.run("rank", ontology.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .startsWith("dip: Only SubClassOf, DisjointClasses and EquivalentClasses");
  }

  @Test
  void problemsThatDoNotStopTheReadingAreReportedAsWarnings() {
    Path file =
        Dip.ontology(
            folder,
            "warnings.ofn",
            """
            SubClassOf(Annotation(dip:defeasible "yes") :Bird :Flies)
            AnnotationAssertion(:eats :tweety :fish)
            """);
    var result = Dip.run("rank", file.toString());
    assertThat(result.status()).isZero();
    assertThat(result.err())
        .contains("warning: The axiom SubClassOf(")
        .contains("read as strict")
        .contains("warning: 1 statement(s) with the property");
    assertThat(result.out()).contains("No defaults.");
  }

  @Test
  void aMissingOntologyFileIsReported() {
    var result = Dip.run("rank", folder.resolve("missing.ofn").toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).startsWith("dip: Cannot read the ontology file ");
  }

  /// The file name ends in .ofn, so only the functional syntax parser reads it, and it says
  /// where the mistake is.
  @Test
  void aMistakeInAFileWhoseNameGivesItsFormatIsReportedWithItsPlace() throws IOException {
    Path cutOff = Files.writeString(folder.resolve("cut-off.ofn"), cutOffPenguins());
    var result = Dip.run("rank", cutOff.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .contains("as OWL Functional Syntax, which its file name suggests (line ");
  }

  /// OWLAPI's OBO parser accepts a functional syntax file that was cut off halfway. A name
  /// ending in .owl does not say which format the file is in, so every parser is tried.
  @Test
  void aFileThatOnlyTheOboParserReadsIsRefusedUnlessItIsAnOboFile() throws IOException {
    Path cutOff = Files.writeString(folder.resolve("cut-off.owl"), cutOffPenguins());
    var result = Dip.run("rank", cutOff.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("only the OBO parser accepts it");
  }

  @Test
  void aMissingImportIsReportedInOneLine() {
    Path importing =
        Dip.ontology(
            folder, "importing.ofn", "Import(<file:/no/such/folder/other.ofn>)\n" + Dip.PENGUINS);
    var result = Dip.run("rank", importing.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .startsWith("dip: Cannot load file:/no/such/folder/other.ofn, which ")
        .doesNotContain("\tat ");
  }

  @Test
  void aFolderIsNotAnOntologyFile() {
    var result = Dip.run("rank", folder.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).endsWith("it is a folder\n");
  }

  private String cutOffPenguins() throws IOException {
    String whole = Files.readString(Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS));
    return whole.substring(0, 150);
  }

  @Test
  void anOboFileIsRead() throws IOException {
    Path obo =
        Files.writeString(
            folder.resolve("birds.obo"),
            """
            format-version: 1.2
            ontology: birds

            [Term]
            id: B:1
            name: bird
            """);
    assertThat(Dip.run("rank", obo.toString()).status()).isZero();
  }

  @Test
  void aFileWithNoAxiomsIsRefused() throws IOException {
    Path empty = Files.writeString(folder.resolve("empty.owl"), "");
    var result = Dip.run("rank", empty.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("has no axioms");
  }
}
