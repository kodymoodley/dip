package io.github.kodymoodley.dip.reference;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/// Runs every case in `test-cases/` against the reference reasoner as part of the build.
class TestCasesTest {

  @Test
  void everyExpectedAnswerHolds() throws Exception {
    // Maven runs tests with the module folder as the working directory.
    assertThat(CaseRunner.failures(Path.of("..", "test-cases"))).isEmpty();
  }
}
