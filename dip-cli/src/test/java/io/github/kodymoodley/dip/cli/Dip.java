package io.github.kodymoodley.dip.cli;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import picocli.CommandLine;
import picocli.CommandLine.Help.Ansi;

/// Runs the `dip` command in the test's own JVM and captures what it prints.
final class Dip {

  /// Birds usually fly and have wings; penguins are birds that usually do not fly. Tweety is a
  /// penguin.
  static final String PENGUINS =
      """
      SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
      SubClassOf(Annotation(dip:defeasible "true") :Bird :HasWings)
      SubClassOf(:Penguin :Bird)
      SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
      ClassAssertion(:Penguin :tweety)
      """;

  private static final String PREFIXES =
      """
      Prefix(:=<urn:test#>)
      Prefix(owl:=<http://www.w3.org/2002/07/owl#>)
      Prefix(xsd:=<http://www.w3.org/2001/XMLSchema#>)
      Prefix(dip:=<http://cair.org.za/>)
      """;

  /// What a run printed, with every line ending written `\n`, and its exit status.
  record Result(int status, String out, String err) {}

  private Dip() {}

  /// Runs `dip` with the arguments, without colours.
  static Result run(String... args) {
    var out = new StringWriter();
    var err = new StringWriter();
    CommandLine commandLine = Main.commandLine();
    commandLine.setOut(new PrintWriter(out, true));
    commandLine.setErr(new PrintWriter(err, true));
    commandLine.setColorScheme(CommandLine.Help.defaultColorScheme(Ansi.OFF));
    int status = commandLine.execute(args);
    return new Result(status, unixLines(out.toString()), unixLines(err.toString()));
  }

  /// Writes the axioms, in OWL functional syntax with `:` for `urn:test#`, as an ontology file.
  static Path ontology(Path folder, String name, String axioms) {
    try {
      return Files.writeString(
          folder.resolve(name), PREFIXES + "Ontology(<urn:test>\n" + axioms + ")\n");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String unixLines(String text) {
    return text.replace("\r\n", "\n");
  }
}
