package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Default;
import io.github.kodymoodley.dip.Ranking;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Collection;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/// `dip rank`: whether the ontology is consistent, and the ranking of its defaults.
@Command(
    name = "rank",
    description = {
      "Says whether the ontology is consistent and shows the ranking of its defaults.",
      "Rank 0 holds the most typical defaults. A default of infinite rank holds for no typical"
          + " instance at all, so it is treated as a strict axiom."
    })
final class RankCommand implements Callable<Integer> {

  @Mixin private KnowledgeBaseOptions options;
  @Spec private CommandSpec spec;

  @Override
  public Integer call() throws IOException {
    KnowledgeBaseOptions.Input input = options.read(spec.commandLine().getErr());
    PrintWriter out = spec.commandLine().getOut();
    try (var reasoner = options.openReasoner(input.knowledgeBase(), spec.commandLine().getErr())) {
      out.println("Consistent: " + Table.yesOrNo(reasoner.isConsistent()));
      Ranking ranking = reasoner.ranking();
      if (ranking.ranks().isEmpty() && ranking.infiniteRank().isEmpty()) {
        out.println("No defaults.");
      }
      for (int i = 0; i <= ranking.highestRank(); i++) {
        printDefaults(out, "Rank " + i, ranking.ranks().get(i), input.syntax());
      }
      if (!ranking.infiniteRank().isEmpty()) {
        printDefaults(out, "Infinite rank", ranking.infiniteRank(), input.syntax());
      }
    }
    return 0;
  }

  private static void printDefaults(
      PrintWriter out, String heading, Collection<Default> defaults, ManchesterSyntax syntax) {
    out.println(heading + ":");
    for (Default d : defaults) {
      out.println("  " + syntax.render(d));
    }
  }
}
