package io.github.kodymoodley.dip.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/// Runs every case in `test-cases/` against the reference reasoner as part of the build, one
/// test per case, so that a failure names its case.
class TestCasesTest {

  /// The id of each case: the name of its JSON file without the extension, which the README
  /// asks to be the same as the id.
  static List<String> caseIds() throws IOException {
    try (Stream<Path> files = Files.list(TestCaseFolder.find())) {
      return files
          .map(f -> f.getFileName().toString())
          .filter(name -> name.endsWith(".json"))
          .map(name -> name.substring(0, name.length() - ".json".length()))
          .sorted()
          .toList();
    }
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("caseIds")
  void everyExpectedAnswerHolds(String caseId) throws Exception {
    assertThat(CaseRunner.failures(TestCaseFolder.find(), caseId)).isEmpty();
  }
}
