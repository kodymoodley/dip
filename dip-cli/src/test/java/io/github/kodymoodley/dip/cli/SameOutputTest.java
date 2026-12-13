package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kodymoodley.dip.reference.TestCaseFolder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/// The same command gives the same output, byte for byte, in separate runs of Java and in
/// another language setting. Each run of Java orders hashed collections differently, so only
/// separate runs can show whether that order reaches the output.
class SameOutputTest {

  @Test
  void theOutputIsTheSameInEveryRunOfJava() throws IOException, InterruptedException {
    Path folder = TestCaseFolder.find();
    for (List<String> command :
        List.of(
            List.of("rank", folder.resolve("lc-tie-lower-rank.ofn").toString()),
            List.of(
                "instance", folder.resolve("abox-nixon.ofn").toString(), "nixon", "Pacifist"))) {
      byte[] first = run(command, List.of());
      assertThat(first).isNotEmpty();
      assertThat(run(command, List.of())).as("second run of %s", command).isEqualTo(first);
      assertThat(run(command, List.of("-Duser.language=tr", "-Duser.country=TR")))
          .as("run of %s in Turkish", command)
          .isEqualTo(first);
    }
  }

  /// The standard output of `dip` run in a new Java process with the given Java options.
  private static byte[] run(List<String> arguments, List<String> javaOptions)
      throws IOException, InterruptedException {
    List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(javaOptions);
    command.add("-cp");
    command.add(System.getProperty("java.class.path"));
    command.add(Main.class.getName());
    command.addAll(arguments);
    Process process =
        new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    byte[] out = process.getInputStream().readAllBytes();
    assertThat(process.waitFor()).as("exit status of %s", arguments).isZero();
    return out;
  }
}
