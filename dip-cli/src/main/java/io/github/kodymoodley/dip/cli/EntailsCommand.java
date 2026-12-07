package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import io.github.kodymoodley.dip.Default;
import io.github.kodymoodley.dip.DefeasibleReasoner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/// `dip entails`: whether a question about two classes follows, strictly and in each closure.
@Command(
    name = "entails",
    description = {
      "Answers whether a question about two classes follows from the ontology: strictly, and"
          + " for typical instances in each closure.",
      "Write the question as Protégé writes axioms, with the short names of the ontology:"
          + " 'Penguin SubClassOf not Flies' asks whether typical penguins do not fly,"
          + " 'A EquivalentTo B' whether typical instances of A and of B are the same, and"
          + " 'A DisjointWith B' whether no typical instance of A or of B is in both."
    })
final class EntailsCommand implements Callable<Integer> {

  @Mixin private KnowledgeBaseOptions options;
  @Spec private CommandSpec spec;

  @Parameters(index = "1", paramLabel = "QUESTION", description = "The question, in quotes.")
  private String question;

  @Option(
      names = {"-c", "--closure"},
      paramLabel = "CLOSURE",
      converter = ClosureNames.class,
      description = ClosureNames.OPTION_DESCRIPTION)
  private List<Closure> closures = new ArrayList<>();

  @Override
  public Integer call() throws IOException {
    KnowledgeBaseOptions.Input input = options.read();
    ManchesterSyntax.ClassQuestion parsed = input.syntax().classQuestion(question);
    Default asked = parsed.asDefault();
    try (var reasoner = options.openReasoner(input.knowledgeBase(), spec.commandLine().getErr())) {
      Commands.requireConsistent(reasoner);
      List<List<String>> rows = new ArrayList<>();
      rows.add(
          List.of(
              "strict",
              Table.yesOrNo(reasoner.entailsSubsumption(asked.antecedent(), asked.consequent()))));
      for (Closure closure : ClosureNames.chosen(closures, EnumSet.allOf(Closure.class))) {
        rows.add(List.of(ClosureNames.label(closure), answer(reasoner, closure, asked)));
      }
      spec.commandLine().getOut().println(input.syntax().render(parsed));
      Table.print(spec.commandLine().getOut(), rows);
    }
    return 0;
  }

  private static String answer(DefeasibleReasoner reasoner, Closure closure, Default asked) {
    return Table.yesOrNo(reasoner.entailsDefault(closure, asked.antecedent(), asked.consequent()));
  }
}
