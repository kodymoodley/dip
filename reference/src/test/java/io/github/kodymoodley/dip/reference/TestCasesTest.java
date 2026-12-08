package io.github.kodymoodley.dip.reference;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/// Runs every case in `test-cases/` against the reference reasoner as part of the build.
class TestCasesTest {

  @Test
  void everyExpectedAnswerHolds() throws Exception {
    assertThat(CaseRunner.failures(TestCaseFolder.find())).isEmpty();
  }
}
