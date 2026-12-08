package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MainTest {

  @Test
  void withoutACommandTheCommandsAreListed() {
    var result = Dip.run();
    assertThat(result.status()).isEqualTo(2);
    assertThat(result.err())
        .contains("Missing a command: rank, entails or instance")
        .contains("rank")
        .contains("entails")
        .contains("instance");
  }

  @Test
  void helpForACommandDescribesItsOptions() {
    var result = Dip.run("help", "entails");
    assertThat(result.status()).isZero();
    assertThat(result.out()).contains("--closure").contains("--ranking").contains("EquivalentTo");
  }

  @Test
  void theVersionIsShown() {
    var result = Dip.run("--version");
    assertThat(result.status()).isZero();
    assertThat(result.out()).startsWith("dip ");
  }

  @Test
  void anUnknownCommandIsAUsageError() {
    assertThat(Dip.run("classify").status()).isEqualTo(2);
  }

  @Test
  void eachCommandHasItsOwnHelpOption() {
    for (String command : new String[] {"rank", "entails", "instance"}) {
      var result = Dip.run(command, "--help");
      assertThat(result.status()).as(command).isZero();
      assertThat(result.out()).as(command).startsWith("Usage: dip " + command);
    }
  }
}
