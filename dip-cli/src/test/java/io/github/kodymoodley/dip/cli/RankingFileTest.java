package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// The `--ranking FILE` option: a saved ranking is used when it belongs to the ontology, and
/// made or made again otherwise.
class RankingFileTest {

  private static final String QUESTION = "Penguin SubClassOf HasWings";

  @TempDir Path folder;
  private Path penguins;
  private Path rankingFile;

  @BeforeEach
  void writeOntology() {
    penguins = Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS);
    rankingFile = folder.resolve("ranking.ofn");
  }

  @Test
  void aMissingRankingFileIsMadeAndSaid() {
    var result = entails(penguins);
    assertThat(result.status()).isZero();
    assertThat(rankingFile).exists();
    assertThat(result.err()).isEqualTo("note: saved the ranking to " + rankingFile + "\n");
    assertThat(result.out()).isEqualTo(Dip.run("entails", penguins.toString(), QUESTION).out());
  }

  @Test
  void aRankingFileThatBelongsToTheOntologyIsUsedAsItIs() throws IOException {
    entails(penguins);
    String saved = Files.readString(rankingFile);
    var result = entails(penguins);
    assertThat(result.err()).isEmpty();
    assertThat(Files.readString(rankingFile)).isEqualTo(saved);
    assertThat(result.out()).contains("basic relevant    yes");
  }

  @Test
  void aRankingFileOfAnEarlierVersionOfTheOntologyIsMadeAgainAndSaid() throws IOException {
    entails(penguins);
    String saved = Files.readString(rankingFile);
    Path changed =
        Dip.ontology(
            folder,
            "penguins.ofn",
            Dip.PENGUINS + "SubClassOf(Annotation(dip:defeasible \"true\") :Penguin :Swims)\n");
    var result = entails(changed);
    assertThat(result.status()).isZero();
    assertThat(result.err())
        .contains(
            "not using the ranking in "
                + rankingFile
                + ": The ranking was saved for a different knowledge base")
        .contains("saved the ranking to " + rankingFile);
    assertThat(Files.readString(rankingFile)).isNotEqualTo(saved);
  }

  @Test
  void aFileThatIsNotASavedRankingIsLeftUnchanged() throws IOException {
    String ontologyText = Files.readString(penguins);
    var result =
        Dip.run("entails", penguins.toString(), QUESTION, "--ranking", penguins.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("is not a saved ranking, so it was left unchanged");
    assertThat(Files.readString(penguins)).isEqualTo(ontologyText);
  }

  @Test
  void aRankingFileThatCannotBeReadIsLeftUnchangedAndSaysWhy() throws IOException {
    Files.writeString(rankingFile, "not an ontology");
    var result = entails(penguins);
    assertThat(result.status()).isEqualTo(1);
    assertThat(Files.readString(rankingFile)).isEqualTo("not an ontology");
    assertThat(result.err())
        .contains("it is not an ontology in OWL functional syntax")
        .doesNotContain("Stack trace");
  }

  @Test
  void aRankingFileInAFolderThatDoesNotExistIsReportedClearly() {
    Path missing = folder.resolve("missing").resolve("ranking.ofn");
    var result = Dip.run("entails", penguins.toString(), QUESTION, "--ranking", missing.toString());
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("the folder does not exist");
  }

  @Test
  void theRankCommandSavesAndUsesTheRankingToo() {
    var first = Dip.run("rank", penguins.toString(), "--ranking", rankingFile.toString());
    var second = Dip.run("rank", penguins.toString(), "--ranking", rankingFile.toString());
    assertThat(first.err()).contains("saved the ranking");
    assertThat(second.err()).isEmpty();
    assertThat(second.out()).isEqualTo(first.out());
  }

  private Dip.Result entails(Path ontology) {
    return Dip.run("entails", ontology.toString(), QUESTION, "--ranking", rankingFile.toString());
  }
}
