package io.github.kodymoodley.dip.cli;

import io.github.kodymoodley.dip.Closure;
import io.github.kodymoodley.dip.Default;
import io.github.kodymoodley.dip.DefeasibleReasoner;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLNamedIndividual;

/// The rows of answers that the question commands print (see [Table]).
final class Answers {

  private Answers() {}

  /// Whether all the defaults follow: strictly, as `C ⊑ D`, and in each closure.
  static List<List<String>> forClasses(
      DefeasibleReasoner reasoner, Set<Closure> closures, List<Default> defaults) {
    List<List<String>> rows = new ArrayList<>();
    // allMatch stops at the first default that does not follow, which matters when each
    // question is slow, as in preferential closure.
    boolean strict =
        defaults.stream()
            .allMatch(d -> reasoner.entailsStrictSubsumption(d.antecedent(), d.consequent()));
    rows.add(List.of("strict", Table.yesOrNo(strict)));
    for (Closure closure : closures) {
      boolean holds =
          defaults.stream()
              .allMatch(d -> reasoner.entailsDefault(closure, d.antecedent(), d.consequent()));
      rows.add(List.of(ClosureNames.label(closure), Table.yesOrNo(holds)));
    }
    return rows;
  }

  /// Whether the individual is an instance of the concept: strictly, and in every and in some
  /// extension of each closure.
  static List<List<String>> forIndividual(
      DefeasibleReasoner reasoner,
      Set<Closure> closures,
      OWLNamedIndividual individual,
      OWLClassExpression concept) {
    List<List<String>> rows = new ArrayList<>();
    rows.add(List.of("", "in every extension", "in some extension"));
    String strict = Table.yesOrNo(reasoner.entailsStrictInstance(individual, concept));
    rows.add(List.of("strict", strict, strict));
    for (Closure closure : closures) {
      rows.add(
          List.of(
              ClosureNames.label(closure),
              Table.yesOrNo(reasoner.entailsInstanceInEveryExtension(closure, individual, concept)),
              Table.yesOrNo(
                  reasoner.entailsInstanceInSomeExtension(closure, individual, concept))));
    }
    return rows;
  }
}
