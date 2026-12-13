package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import picocli.CommandLine.TypeConversionException;

/// How `dip` runs and stops: exit statuses, the time limit, failures that are not the user's
/// question, and files that try to make it read or fetch more than they should.
class RunningTest {

  @TempDir Path folder;

  @Test
  void aCommandThatRunsOutOfTimeStopsWithExitStatusThree() {
    Path ontology = Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS);
    var result = Dip.run("rank", "--timeout", "1ms", ontology.toString());
    assertThat(result.status()).isEqualTo(3);
    assertThat(result.err()).isEqualTo("dip: stopped, because the time limit was reached\n");
    assertThat(result.out()).isEmpty();
  }

  @Test
  void aCommandWithinItsTimeLimitAnswersAsUsual() {
    Path ontology = Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS);
    var result = Dip.run("rank", "--timeout", "5m", ontology.toString());
    assertThat(result.status()).isZero();
    assertThat(result.out()).startsWith("Consistent: yes");
  }

  @Test
  void aTimeLimitThatIsNotALengthOfTimeIsAUsageError() {
    Path ontology = Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS);
    var result = Dip.run("rank", "--timeout", "soon", ontology.toString());
    assertThat(result.status()).isEqualTo(2);
    assertThat(result.err()).startsWith("dip: ").contains("'soon' is not a length of time");
  }

  @Test
  void lengthsOfTimeAreReadWithTheirUnits() {
    var durations = new Durations();
    assertThat(durations.convert("250ms")).isEqualTo(Duration.ofMillis(250));
    assertThat(durations.convert("30s")).isEqualTo(Duration.ofSeconds(30));
    assertThat(durations.convert("5m")).isEqualTo(Duration.ofMinutes(5));
    assertThat(durations.convert("2h")).isEqualTo(Duration.ofHours(2));
    assertThat(durations.convert("PT1M30S")).isEqualTo(Duration.ofSeconds(90));
    assertThatExceptionOfType(TypeConversionException.class)
        .isThrownBy(() -> durations.convert("0s"));
  }

  @Test
  void aUsageErrorIsOneLineWithAPointerToTheHelp() {
    var result = Dip.run("rank");
    assertThat(result.status()).isEqualTo(2);
    assertThat(result.err())
        .startsWith("dip: Missing required parameter")
        .endsWith("Run 'dip rank --help' to see how to use it.\n")
        .doesNotContain("Usage:");
  }

  @Test
  void theHelpListsTheExitStatuses() {
    var result = Dip.run("--help");
    assertThat(result.out()).contains("Exit status:").contains("3   The time limit");
  }

  @Test
  void theVersionNamesTheLibrariesThatAnswersDependOn() {
    var result = Dip.run("--version");
    assertThat(result.status()).isZero();
    assertThat(result.out()).contains("OWLAPI 5.").contains("HermiT 1.4.").contains("Java ");
  }

  /// A file that is not an ontology at all, which one of OWLAPI's parsers rejects with an
  /// unchecked exception instead of the usual one.
  @Test
  void aFileThatAParserFailsOnBadlyIsReportedInOneLine() throws IOException {
    Path json = Files.writeString(folder.resolve("tiny.json"), "{\"a\": 1}");
    var result = Dip.run("rank", json.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).startsWith("dip: Cannot read the ontology in").doesNotContain("\tat ");
  }

  @Test
  void anOntologyNestedTooDeeplyIsReportedInOneLine() throws IOException {
    String deep = "ObjectComplementOf(".repeat(20_000) + ":B" + ")".repeat(20_000);
    Path ontology = Dip.ontology(folder, "deep.ofn", "SubClassOf(:A " + deep + ")\n");
    var result = Dip.run("rank", ontology.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("-Xss").doesNotContain("\tat ");
  }

  @Test
  void offlineAnImportFromTheWebIsRefusedWithoutFetchingIt() {
    // A port on which nothing listens: a request would fail, not hang, if one were made.
    Path ontology =
        Dip.ontology(
            folder,
            "imports.ofn",
            "Import(<http://127.0.0.1:9/imported.owl>)\nSubClassOf(:A :B)\n");
    var result = Dip.run("rank", "--offline", ontology.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .contains("imports http://127.0.0.1:9/imported.owl")
        .contains("--offline");
  }

  @Test
  void aFailureToWriteTheOutputGivesExitStatusOne() {
    Path ontology = Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS);
    var broken =
        new PrintStream(
            new OutputStream() {
              @Override
              public void write(int b) throws IOException {
                throw new IOException("disk full");
              }
            },
            true,
            StandardCharsets.UTF_8);
    var err = new StringWriter();
    int status =
        Main.run(
            new String[] {"rank", ontology.toString()},
            new UnixLinesWriter(broken),
            new PrintWriter(err, true));
    assertThat(status).isEqualTo(1);
    assertThat(err.toString()).contains("dip: cannot write the output");
  }

  @Test
  void everyLineOfTheOutputEndsWithALineFeed() {
    var bytes = new java.io.ByteArrayOutputStream();
    var writer = new UnixLinesWriter(new PrintStream(bytes, true, StandardCharsets.UTF_8));
    writer.println("one");
    writer.println("two");
    assertThat(bytes.toString(StandardCharsets.UTF_8)).isEqualTo("one\ntwo\n");
  }

  /// An external entity in RDF/XML must not be read into the ontology. OWLAPI's parser setup
  /// stops it; this test keeps that true when OWLAPI or Java is upgraded.
  @Test
  void anExternalEntityInRdfXmlIsNotRead() throws IOException, OWLOntologyCreationException {
    Files.writeString(folder.resolve("secret.txt"), "TOP-SECRET");
    Path file =
        Files.writeString(
            folder.resolve("xxe.owl"),
            """
            <?xml version="1.0"?>
            <!DOCTYPE rdf:RDF [
              <!ENTITY xxe SYSTEM "secret.txt">
            ]>
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                     xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
                     xmlns:owl="http://www.w3.org/2002/07/owl#">
              <owl:Ontology rdf:about="http://example.org/xxe"/>
              <owl:Class rdf:about="http://example.org/A">
                <rdfs:label>leak:&xxe;</rdfs:label>
              </owl:Class>
            </rdf:RDF>
            """);
    OWLOntology ontology =
        OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(file.toFile());
    assertThat(ontology.toString() + ontology.axioms().toList()).doesNotContain("TOP-SECRET");
  }

  /// Entities that expand to a billion characters must be refused quickly, not fill the memory.
  @Test
  @Timeout(value = 30, unit = TimeUnit.SECONDS)
  void aFileOfNestedEntitiesIsRefusedQuickly() throws IOException {
    StringBuilder entities = new StringBuilder(" <!ENTITY lol \"lol\">\n");
    for (int i = 1; i <= 9; i++) {
      String previous = i == 1 ? "&lol;" : "&lol" + (i - 1) + ";";
      entities
          .append(" <!ENTITY lol")
          .append(i)
          .append(" \"")
          .append(previous.repeat(10))
          .append("\">\n");
    }
    Path file =
        Files.writeString(
            folder.resolve("laughs.owl"),
            """
            <?xml version="1.0"?>
            <!DOCTYPE rdf:RDF [
            %s]>
            <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                     xmlns:rdfs="http://www.w3.org/2000/01/rdf-schema#"
                     xmlns:owl="http://www.w3.org/2002/07/owl#">
              <owl:Ontology rdf:about="http://example.org/lol"/>
              <owl:Class rdf:about="http://example.org/A">
                <rdfs:label>&lol9;</rdfs:label>
              </owl:Class>
            </rdf:RDF>
            """
                .formatted(entities));
    var result = Dip.run("rank", file.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).startsWith("dip: Cannot read the ontology");
  }
}
