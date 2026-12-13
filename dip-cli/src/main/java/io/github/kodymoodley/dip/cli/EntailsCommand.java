package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/// `dip entails`: whether a question about two classes follows, strictly and in each closure.
@Command(
    name = "entails",
    description = {
      "Answers whether a question follows from the ontology: strictly, and for typical"
          + " instances in each closure.",
      "Write the question as one axiom, as Protégé writes axioms, with the names of the ontology"
          + " (short names, prefixed names such as a:Bird, or full IRIs in angle brackets). Both"
          + " sides can be any class expressions:",
      "  'Penguin SubClassOf not Flies'  do typical penguins not fly?",
      "  'A EquivalentTo B'  are the typical instances of A and of B the same?",
      "  'A DisjointWith B'  is no typical instance of A or of B in both?",
      "  'EquivalentClasses: A, B, C' and 'DisjointClasses: A, B, C'  the same for several"
          + " classes; disjointness must hold for every pair.",
      "  'tweety Type not Flies'  is Tweety presumably not a flier? Answered as by the instance"
          + " command.",
      "  'kody friendOf john'  is Kody presumably a friend of John? The same as 'kody Type"
          + " friendOf value john'."
    })
final class EntailsCommand implements Callable<Integer> {

  @Mixin private KnowledgeBaseOptions options;
  @Spec private CommandSpec spec;

  @Parameters(index = "1", paramLabel = "QUESTION", description = "The question, in quotes.")
  private String question;

  @Mixin private ClosureOptions closures;

  @Override
  public Integer call() throws IOException {
    KnowledgeBaseOptions.Input input = options.read(spec.commandLine().getErr());
    Question parsed = input.syntax().question(question);
    Set<Closure> chosen =
        switch (parsed) {
          case Question.Classes _ -> closures.chosen();
          case Question.Instance _ -> closures.chosenForIndividuals(spec.commandLine());
        };
    try (var reasoner =
        options.openConsistentReasoner(input.knowledgeBase(), spec.commandLine().getErr())) {
      List<List<String>> rows =
          switch (parsed) {
            case Question.Classes classes ->
                Answers.forClasses(reasoner, chosen, classes.asDefaults());
            case Question.Instance instance ->
                Answers.forIndividual(reasoner, chosen, instance.individual(), instance.concept());
          };
      spec.commandLine().getOut().println(input.syntax().render(parsed));
      Table.print(spec.commandLine().getOut(), rows);
    }
    return 0;
  }
}
