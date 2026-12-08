package io.github.kodymoodley.dip.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.kodymoodley.dip.Closure;
import io.github.kodymoodley.dip.reference.TestCaseFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/// Asks every query of the consistent cases in `test-cases/` through the command line, and
/// checks each answer line against the expected answers, which come from the papers
/// (test-cases/README.md). A query `C |~ D` is asked as `C SubClassOf D`; its closure lines must
/// match. A query `C SubClassOf D` is strict; its strict line must match.
class TestCasesTest {

  @TempDir Path folder;

  static Stream<Path> consistentCasesWithQueries() throws IOException {
    try (Stream<Path> files = Files.list(TestCaseFolder.find())) {
      return files
          .filter(f -> f.toString().endsWith(".json"))
          .sorted()
          .filter(TestCasesTest::isConsistentWithQueries)
          .toList()
          .stream();
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("consistentCasesWithQueries")
  void everyQueryHasTheExpectedAnswerOnTheCommandLine(Path caseFile) {
    JsonNode testCase = read(caseFile);
    Path ontology = caseFile.resolveSibling(testCase.get("ontology").asText());
    Path ranking = folder.resolve("ranking.ofn");
    var softly = new SoftAssertions();
    for (JsonNode entailment : testCase.get("entailments")) {
      String query = entailment.get("query").asText();
      boolean defeasible = query.contains("|~");
      var result =
          Dip.run(
              "entails",
              ontology.toString(),
              query.replace("|~", "SubClassOf"),
              "--ranking",
              ranking.toString());
      softly.assertThat(result.status()).as("exit status of '%s'", query).isZero();
      List<String> lines = result.out().lines().toList();
      for (Closure closure : Closure.values()) {
        boolean expected =
            entailment.get("expected").get(TestCaseFolder.closureName(closure.name())).asBoolean();
        String row = defeasible ? ClosureNames.label(closure) : "strict";
        softly
            .assertThat(lines)
            .as("'%s' in %s", query, closure)
            .anyMatch(line -> line.matches("\\s+" + row + "\\s+" + Table.yesOrNo(expected)));
      }
    }
    softly.assertAll();
  }

  private static boolean isConsistentWithQueries(Path caseFile) {
    JsonNode testCase = read(caseFile);
    return testCase.get("consistent").asBoolean() && testCase.has("entailments");
  }

  private static JsonNode read(Path file) {
    try {
      return new ObjectMapper().readTree(file.toFile());
    } catch (IOException e) {
      throw new IllegalStateException("Cannot read " + file, e);
    }
  }
}
