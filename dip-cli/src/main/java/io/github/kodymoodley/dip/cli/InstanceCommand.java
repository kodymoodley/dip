package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import io.github.kodymoodley.dip.DefeasibleReasoner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.Callable;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/// `dip instance`: whether an individual is presumably an instance of a class, in each closure.
@Command(
    name = "instance",
    description = {
      "Answers whether an individual is an instance of a class: strictly, and presumably in"
          + " each closure except preferential closure, which has no procedure for individuals.",
      "Names can be written as short names, as prefixed names such as a:tweety, or as full IRIs"
          + " in angle brackets.",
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
    for (Closure closure : Closure.values()) {
      if (!closure.appliesToIndividuals() && closures.named(closure)) {
        throw new ParameterException(
            spec.commandLine(),
            "The "
                + ClosureNames.label(closure)
                + " closure has no procedure for questions about individuals;"
                + " choose another closure");
      }
    }
    KnowledgeBaseOptions.Input input = options.read();
    OWLNamedIndividual individual = input.syntax().individual(individualName);
    OWLClassExpression concept = input.syntax().classExpression(className);
    try (var reasoner =
        options.openConsistentReasoner(input.knowledgeBase(), spec.commandLine().getErr())) {
      List<List<String>> rows = new ArrayList<>();
      rows.add(List.of("", "in every extension", "in some extension"));
      String strict = Table.yesOrNo(reasoner.entailsInstance(individual, concept));
      rows.add(List.of("strict", strict, strict));
      EnumSet<Closure> forIndividuals = EnumSet.noneOf(Closure.class);
      for (Closure closure : Closure.values()) {
        if (closure.appliesToIndividuals()) {
          forIndividuals.add(closure);
        }
      }
      for (Closure closure : closures.chosen(forIndividuals)) {
        rows.add(answers(reasoner, closure, individual, concept));
      }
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

  private static List<String> answers(
      DefeasibleReasoner reasoner,
      Closure closure,
      OWLNamedIndividual individual,
      OWLClassExpression concept) {
    return List.of(
        ClosureNames.label(closure),
        Table.yesOrNo(reasoner.entailsInstanceInEveryExtension(closure, individual, concept)),
        Table.yesOrNo(reasoner.entailsInstanceInSomeExtension(closure, individual, concept)));
  }
}
