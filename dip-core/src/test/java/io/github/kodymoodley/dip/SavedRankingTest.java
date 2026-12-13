package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static io.github.kodymoodley.dip.Owl.ontology;
import static io.github.kodymoodley.dip.Owl.sub;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.sun.net.httpserver.HttpServer;
import io.github.kodymoodley.dip.TestCases.TestCase;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLOntology;

class SavedRankingTest {

  private static final String BIRDS_FLY = ":Bird :Flies";
  private static final String PENGUINS_DO_NOT_FLY = ":Penguin ObjectComplementOf(:Flies)";

  @TempDir Path folder;

  static Stream<TestCase> allCases() {
    return TestCases.all();
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("allCases")
  void aSavedRankingReadsBackEqualToTheOriginal(TestCase testCase) throws Exception {
    var kb = KnowledgeBase.from(testCase.ontology());
    Path file = folder.resolve("ranking.ofn");
    try (var reasoner = DefeasibleReasoner.of(kb)) {
      SavedRanking.save(kb, reasoner.ranking(), file);
      assertThat(SavedRanking.load(kb, file)).isEqualTo(reasoner.ranking());
    }
  }

  @Test
  void theFileIsInFunctionalSyntaxWithEachRankAsAnAnnotation() throws Exception {
    Path file = folder.resolve("ranking.ofn");
    SavedRanking.save(KnowledgeBases.PENGUINS, ranking(KnowledgeBases.PENGUINS), file);
    assertThat(Files.readString(file))
        .contains("Prefix(dip:=<http://cair.org.za/>)")
        .contains("Annotation(dip:rankingFormat \"1\")")
        .contains("Annotation(dip:fingerprint \"sha256:")
        .contains("Annotation(dip:rank \"0\"^^xsd:integer)")
        .contains("Annotation(dip:rank \"1\"^^xsd:integer)");
  }

  /// Uses a knowledge base whose defaults of infinite rank are found in two passes, in an order
  /// different from that of the knowledge base.
  @Test
  void defaultsOfInfiniteRankAreSavedAsInfiniteAndReadBackEqual() throws Exception {
    var kb = KnowledgeBases.INFINITE_IN_TWO_PASSES;
    Path file = folder.resolve("ranking.ofn");
    Ranking ranking = ranking(kb);
    SavedRanking.save(kb, ranking, file);
    assertThat(Files.readString(file)).contains("Annotation(dip:rank \"infinite\")");
    assertThat(SavedRanking.load(kb, file)).isEqualTo(ranking);
  }

  @Test
  void aRankingIsRejectedForAKnowledgeBaseWithAnotherStrictAxiom() throws Exception {
    Path file = folder.resolve("ranking.ofn");
    SavedRanking.save(KnowledgeBases.PENGUINS, ranking(KnowledgeBases.PENGUINS), file);
    var changed = withStrictAxiom(KnowledgeBases.PENGUINS, sub(cls("Penguin"), cls("Swims")));
    assertThatExceptionOfType(RankingMismatchException.class)
        .isThrownBy(() -> SavedRanking.load(changed, file))
        .withMessageContaining("different knowledge base");
  }

  @Test
  void aRankingIsRejectedForAKnowledgeBaseWithAnotherDefault() throws Exception {
    OWLOntology saved =
        SavedRanking.toOntology(KnowledgeBases.PENGUINS, ranking(KnowledgeBases.PENGUINS));
    List<Default> defaults = new ArrayList<>(KnowledgeBases.PENGUINS.defaults());
    defaults.add(new Default(cls("Penguin"), cls("Swims")));
    var changed = KnowledgeBase.of(KnowledgeBases.PENGUINS.strictAxioms(), defaults, Set.of());
    assertThatExceptionOfType(RankingMismatchException.class)
        .isThrownBy(() -> SavedRanking.fromOntology(changed, saved));
  }

  @Test
  void aRankingOfAnotherKnowledgeBaseIsNotSaved() {
    var other = withStrictAxiom(KnowledgeBases.PENGUINS, sub(cls("Penguin"), cls("Swims")));
    assertThatIllegalArgumentException()
        .isThrownBy(() -> SavedRanking.toOntology(other, ranking(KnowledgeBases.PENGUINS)));
  }

  @Test
  void anOntologyWithoutAFingerprintIsNotASavedRanking() {
    OWLOntology saved =
        ontology(
            """
            Annotation(dip:rankingFormat "1")
            SubClassOf(Annotation(dip:rank "0") %s)
            """
                .formatted(BIRDS_FLY));
    assertThatExceptionOfType(MalformedRankingException.class)
        .isThrownBy(() -> SavedRanking.fromOntology(KnowledgeBases.PENGUINS, saved))
        .withMessageContaining("fingerprint");
  }

  @Test
  void aRankingInAnotherFormatVersionCannotBeUsed() {
    OWLOntology saved =
        saved("2", "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY));
    assertThatExceptionOfType(RankingMismatchException.class)
        .isThrownBy(() -> SavedRanking.fromOntology(KnowledgeBases.PENGUINS, saved))
        .withMessageContaining("format version 2");
  }

  @Test
  void savingTheSameRankingTwiceGivesTheSameFile() throws IOException {
    Path first = folder.resolve("first.ofn");
    Path second = folder.resolve("second.ofn");
    Ranking ranking = ranking(KnowledgeBases.PENGUINS);
    SavedRanking.save(KnowledgeBases.PENGUINS, ranking, first);
    SavedRanking.save(KnowledgeBases.PENGUINS, ranking, second);
    assertThat(Files.readString(second)).isEqualTo(Files.readString(first));
  }

  @Test
  void aRankChangedByHandIsNoticed() throws IOException {
    Path file = savedFile();
    String saved = Files.readString(file);
    // Moves the Penguin default from rank 1 down to rank 0.
    String changed =
        saved.replace(
            "Annotation(dip:rank \"1\"^^xsd:integer)", "Annotation(dip:rank \"0\"^^xsd:integer)");
    assertThat(changed).isNotEqualTo(saved);
    Files.writeString(file, changed);
    assertThatExceptionOfType(MalformedRankingException.class)
        .isThrownBy(() -> SavedRanking.load(KnowledgeBases.PENGUINS, file))
        .withMessageContaining("changed by hand");
  }

  /// A saved ranking that declares an import is refused without fetching the import, so that
  /// reading a ranking file never makes a request that the file chooses.
  @Test
  void anImportInASavedRankingIsNotFetched() throws IOException {
    AtomicInteger requests = new AtomicInteger();
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/",
        exchange -> {
          requests.incrementAndGet();
          exchange.sendResponseHeaders(404, -1);
          exchange.close();
        });
    server.start();
    try {
      String host = server.getAddress().getAddress().getHostAddress();
      String address =
          "http://"
              + (host.contains(":") ? "[" + host + "]" : host)
              + ":"
              + server.getAddress().getPort()
              + "/imported.owl";
      String saved =
          Files.readString(savedFile())
              .replaceFirst("Ontology\\(<([^>]*)>", "Ontology(<$1>\nImport(<" + address + ">)");
      Path file = Files.writeString(folder.resolve("imports-web.ofn"), saved);
      assertThatExceptionOfType(MalformedRankingException.class)
          .isThrownBy(() -> SavedRanking.load(KnowledgeBases.PENGUINS, file))
          .withMessageContaining("imports no other ontology");
    } finally {
      server.stop(0);
    }
    assertThat(requests).hasValue(0);
  }

  @Test
  void aSavedRankingThatImportsAnotherOntologyIsRejected() throws IOException {
    String saved =
        Files.readString(savedFile())
            .replaceFirst(
                "Ontology\\(<([^>]*)>", "Ontology(<$1>\nImport(<file:missing-import.ofn>)");
    Path file = Files.writeString(folder.resolve("imports.ofn"), saved);
    assertThatExceptionOfType(MalformedRankingException.class)
        .isThrownBy(() -> SavedRanking.load(KnowledgeBases.PENGUINS, file))
        .withMessageContaining("imports no other ontology");
  }

  @Test
  void aRankingFileWithAMistakeSaysWhereWithoutTheParserLog() throws IOException {
    Path file = Files.writeString(folder.resolve("broken.ofn"), "Ontology(<urn:x>\nSubClassOf(");
    assertThatIOException()
        .isThrownBy(() -> SavedRanking.load(KnowledgeBases.PENGUINS, file))
        .withMessageContaining("is not an ontology in OWL functional syntax (line")
        .withMessageNotContaining("Stack trace");
  }

  @Test
  void aDefaultWithoutARankIsRejected() {
    assertMalformed(
        "exactly one rank",
        "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY),
        "SubClassOf(%s)".formatted(PENGUINS_DO_NOT_FLY));
  }

  @Test
  void aDefaultWithTwoRanksIsRejected() {
    assertMalformed(
        "exactly one rank",
        "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY),
        "SubClassOf(Annotation(dip:rank \"1\") Annotation(dip:rank \"2\") %s)"
            .formatted(PENGUINS_DO_NOT_FLY));
  }

  @Test
  void aNegativeRankIsRejected() {
    assertMalformed(
        "cannot be negative",
        "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY),
        "SubClassOf(Annotation(dip:rank \"-1\") %s)".formatted(PENGUINS_DO_NOT_FLY));
  }

  @Test
  void aRankThatIsNotANumberOrInfiniteIsRejected() {
    assertMalformed(
        "non-negative integer or",
        "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY),
        "SubClassOf(Annotation(dip:rank \"high\") %s)".formatted(PENGUINS_DO_NOT_FLY));
  }

  @Test
  void aRankWithNoDefaultsIsRejected() {
    assertMalformed(
        "has no defaults",
        "SubClassOf(Annotation(dip:rank \"1\") %s)".formatted(BIRDS_FLY),
        "SubClassOf(Annotation(dip:rank \"1\") %s)".formatted(PENGUINS_DO_NOT_FLY));
  }

  /// Every rank holds a default, so no rank reaches the number of defaults. A very large rank
  /// must give an error, not run out of memory making empty ranks.
  @ParameterizedTest
  @ValueSource(strings = {"2", "2147483647"})
  void aRankThatReachesTheNumberOfDefaultsIsRejected(String rank) {
    OWLOntology saved =
        saved(
            "1",
            "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY),
            "SubClassOf(Annotation(dip:rank \"%s\") %s)".formatted(rank, PENGUINS_DO_NOT_FLY));
    assertThatExceptionOfType(MalformedRankingException.class)
        .isThrownBy(() -> SavedRanking.fromOntology(KnowledgeBases.PENGUINS, saved))
        .withMessageContaining("lower than the number of defaults");
  }

  @Test
  void anAxiomOtherThanSubClassOfIsRejected() {
    assertMalformed(
        "only SubClassOf",
        "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY),
        "SubClassOf(Annotation(dip:rank \"1\") %s)".formatted(PENGUINS_DO_NOT_FLY),
        "ClassAssertion(:Penguin :tweety)");
  }

  @Test
  void defaultsThatDifferFromThoseOfTheKnowledgeBaseAreRejected() {
    assertMalformed(
        "does not have the defaults",
        "SubClassOf(Annotation(dip:rank \"0\") %s)".formatted(BIRDS_FLY));
  }

  @Test
  void savingIntoAFolderThatDoesNotExistSaysSo() {
    Path file = folder.resolve("missing").resolve("ranking.ofn");
    assertThatIOException()
        .isThrownBy(() ->
            SavedRanking.save(KnowledgeBases.PENGUINS, ranking(KnowledgeBases.PENGUINS), file))
        .withMessageContaining("the folder does not exist");
  }

  @Test
  void savingReplacesTheFileAndLeavesNoOtherFile() throws IOException {
    Path file = folder.resolve("ranking.ofn");
    Files.writeString(file, "an earlier ranking");
    SavedRanking.save(KnowledgeBases.PENGUINS, ranking(KnowledgeBases.PENGUINS), file);
    try (Stream<Path> files = Files.list(folder)) {
      assertThat(files).containsExactly(file);
    }
    assertThat(Files.readString(file)).contains("dip:rank");
  }

  @Test
  void aFolderIsNotARankingFile() {
    assertThatIOException()
        .isThrownBy(() -> SavedRanking.load(KnowledgeBases.PENGUINS, folder))
        .withMessageEndingWith("it is a folder");
  }

  @Test
  void aFileThatDoesNotExistIsAnInputError() {
    assertThatIOException()
        .isThrownBy(
            () -> SavedRanking.load(KnowledgeBases.PENGUINS, folder.resolve("missing.ofn")));
  }

  /// OWLAPI's OBO parser accepts this broken text, and reads an empty file as Turtle, so the
  /// file must be read as functional syntax only.
  @ParameterizedTest
  @ValueSource(strings = {"Ontology(<urn:x> SubClassOf(", "not an ontology", ""})
  void aFileThatIsNotAnOntologyInFunctionalSyntaxIsAnInputError(String text) throws IOException {
    Path file = Files.writeString(folder.resolve("ranking.ofn"), text);
    assertThatIOException().isThrownBy(() -> SavedRanking.load(KnowledgeBases.PENGUINS, file));
  }

  @Test
  @SuppressWarnings("NullAway") // passes null on purpose
  void nullArgumentsAreRejected() {
    Ranking ranking = ranking(KnowledgeBases.PENGUINS);
    Path file = folder.resolve("ranking.ofn");
    OWLOntology saved = SavedRanking.toOntology(KnowledgeBases.PENGUINS, ranking);
    assertThatNullPointerException().isThrownBy(() -> SavedRanking.toOntology(null, ranking));
    assertThatNullPointerException()
        .isThrownBy(() -> SavedRanking.toOntology(KnowledgeBases.PENGUINS, null));
    assertThatNullPointerException()
        .isThrownBy(() -> SavedRanking.fromOntology(KnowledgeBases.PENGUINS, null));
    assertThatNullPointerException().isThrownBy(() -> SavedRanking.fromOntology(null, saved));
    assertThatNullPointerException().isThrownBy(() -> SavedRanking.save(null, ranking, file));
    assertThatNullPointerException()
        .isThrownBy(() -> SavedRanking.save(KnowledgeBases.PENGUINS, null, file));
    assertThatNullPointerException()
        .isThrownBy(() -> SavedRanking.save(KnowledgeBases.PENGUINS, ranking, null));
    assertThatNullPointerException()
        .isThrownBy(() -> SavedRanking.load(KnowledgeBases.PENGUINS, null));
    assertThatNullPointerException().isThrownBy(() -> SavedRanking.load(null, file));
  }

  /// A saved ranking of [KnowledgeBases#PENGUINS], in a new file.
  private Path savedFile() throws IOException {
    Path file = folder.resolve("saved.ofn");
    SavedRanking.save(KnowledgeBases.PENGUINS, ranking(KnowledgeBases.PENGUINS), file);
    return file;
  }

  private static Ranking ranking(KnowledgeBase kb) {
    try (var reasoner = DefeasibleReasoner.of(kb)) {
      return reasoner.ranking();
    }
  }

  private static KnowledgeBase withStrictAxiom(KnowledgeBase kb, OWLAxiom axiom) {
    Set<OWLAxiom> strict = new LinkedHashSet<>(kb.strictAxioms());
    strict.add(axiom);
    return KnowledgeBase.of(strict, kb.defaults(), kb.assertions());
  }

  /// A saved ranking of [KnowledgeBases#PENGUINS] with the right fingerprint, the given format
  /// version and the given axioms.
  private static OWLOntology saved(String version, String... axioms) {
    return ontology(
        """
        Annotation(dip:rankingFormat "%s")
        Annotation(dip:fingerprint "%s")
        %s
        """
            .formatted(
                version, Fingerprint.of(KnowledgeBases.PENGUINS), String.join("\n", axioms)));
  }

  /// A saved ranking of [KnowledgeBases#PENGUINS] with the right fingerprint and these axioms is
  /// rejected as not being in the format, by the rule whose message contains `expectedMessage`.
  private static void assertMalformed(String expectedMessage, String... axioms) {
    OWLOntology saved = saved("1", axioms);
    assertThatExceptionOfType(MalformedRankingException.class)
        .isThrownBy(() -> SavedRanking.fromOntology(KnowledgeBases.PENGUINS, saved))
        .withMessageContaining(expectedMessage);
  }
}
