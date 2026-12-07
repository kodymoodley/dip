package io.github.kodymoodley.dip.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/// Runs every case in `test-cases/` against the reference reasoner as part of the build.
class TestCasesTest {

  @Test
  void everyExpectedAnswerHolds() throws Exception {
    assertThat(CaseRunner.failures(testCasesFolder())).isEmpty();
  }

  /// The nearest `test-cases` folder in the working directory or one of its parents. Maven runs
  /// tests in the module folder and an IDE may run them in the repository folder; both find it.
  private static Path testCasesFolder() {
    for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
      if (Files.isDirectory(dir.resolve("test-cases"))) {
        return dir.resolve("test-cases");
      }
    }
    throw new IllegalStateException("No test-cases folder in the working directory or above it");
  }
}
