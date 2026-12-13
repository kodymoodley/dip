package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/// `dip instance`: whether an individual is presumably an instance of a class, in each closure.
@Command(
    name = "instance",
    description = {
      "Answers whether an individual is an instance of a class: strictly, and presumably in"
          + " each closure except preferential closure, which has no procedure for individuals.",
      "Names can be written as short names, as prefixed names such as a:tweety, or as full IRIs"
          + " in angle brackets. The entails command asks the same question written as one"
          + " axiom, 'tweety Type not Flies', and also takes role assertions such as"
          + " 'kody friendOf john'.",
      "The defaults give each individual in turn what holds for it. When individuals are linked"
          + " by roles, the order matters and there can be several outcomes, called extensions."
          + " The usual answer is the one that holds in every extension. The work grows quickly"
          + " with the number of individuals, about doubling with each one more."
    })
final class InstanceCommand implements Callable<Integer> {

  @Mixin private KnowledgeBaseOptions options;
  @Spec private CommandSpec spec;

  @Parameters(
      index = "1",
      paramLabel = "INDIVIDUAL",
      description =
          "An individual of the ontology: its short name, a prefixed name such as a:tweety, or"
              + " its full IRI in angle brackets.")
  private String individualName;

  @Parameters(
      index = "2",
      paramLabel = "CLASS",
      description = "A class expression, in quotes, such as 'Bird and not Flies'.")
  private String className;

  @Mixin private ClosureOptions closures;

  @Override
  public Integer call() throws IOException {
    Set<Closure> chosen = closures.chosenForIndividuals(spec.commandLine());
    KnowledgeBaseOptions.Input input = options.read(spec.commandLine().getErr());
    OWLNamedIndividual individual = input.syntax().individual(individualName);
    OWLClassExpression concept = input.syntax().classExpression(className);
    try (var reasoner =
        options.openConsistentReasoner(input.knowledgeBase(), spec.commandLine().getErr())) {
      List<List<String>> rows = Answers.forIndividual(reasoner, chosen, individual, concept);
      spec.commandLine()
          .getOut()
          .println(
              input
                  .syntax()
                  .render(
                      OWLManager.getOWLDataFactory()
                          .getOWLClassAssertionAxiom(concept, individual)));
      Table.print(spec.commandLine().getOut(), rows);
    }
    return 0;
  }
}
