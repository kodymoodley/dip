package io.github.kodymoodley.dip.benchmarks;

import io.github.kodymoodley.dip.Closure;
import io.github.kodymoodley.dip.DefeasibleReasoner;
import io.github.kodymoodley.dip.KnowledgeBase;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/// Prints how many OWL reasoners DIP loads, and how many satisfiability checks it asks, for the
/// same scenarios as the benchmarks. Unlike times, these counts are exact, so a change that
/// should save classical checks can be compared before and after. `LoadCountsTest` fails when a
/// count grows past its recorded limit.
public final class LoadCounts {

  /// The counts for one scenario.
  ///
  /// @param scenario what was asked, and of which knowledge base
  /// @param loads the number of OWL reasoners made
  /// @param checks the number of satisfiability checks asked
  public record Count(String scenario, int loads, int checks) {}

  private LoadCounts() {}

  /// Prints one line per scenario.
  public static void main(String[] args) {
    System.out.printf("%-48s %8s %8s%n", "scenario", "loads", "checks");
    for (Count count : all()) {
      System.out.printf("%-48s %8d %8d%n", count.scenario(), count.loads(), count.checks());
    }
  }

  /// Counts every scenario, always in the same order.
  static List<Count> all() {
    List<Count> counts = new ArrayList<>();
    counts.add(count("rank, 10 kinds", Generated.taxonomy(10), _ -> {}));
    counts.add(count("rank, 30 kinds", Generated.taxonomy(30), _ -> {}));
    for (Closure closure : Closure.values()) {
      counts.add(
          count(
              "concept question, 10 kinds, " + closure,
              Generated.taxonomy(10),
              r -> r.entailsDefault(closure, Generated.cls("K9"), Generated.cls("Q0"))));
    }
    for (boolean linked : new boolean[] {false, true}) {
      for (int n : new int[] {4, 8}) {
        for (Closure closure : List.of(Closure.RATIONAL, Closure.LEXICOGRAPHIC)) {
          counts.add(
              count(
                  "individual, " + n + (linked ? " linked, " : " unlinked, ") + closure,
                  Generated.birds(n, linked),
                  r ->
                      r.entailsInstanceInEveryExtension(
                          closure, Generated.individual(0), Generated.cls("HasWings"))));
        }
      }
    }
    return List.copyOf(counts);
  }

  private static Count count(
      String scenario, KnowledgeBase knowledgeBase, Consumer<DefeasibleReasoner> question) {
    var counting = new Counting();
    try (var reasoner =
        DefeasibleReasoner.builder(knowledgeBase).classicalReasoner(counting.factory()).build()) {
      question.accept(reasoner);
    }
    return new Count(scenario, counting.loads, counting.checks);
  }

  /// HermiT, counting the reasoners it makes and the satisfiability checks they answer. The
  /// basic check that DIP runs on a new reasoner factory is counted too, the same each time.
  private static final class Counting {
    private int loads;
    private int checks;

    OWLReasonerFactory factory() {
      OWLReasonerFactory hermit = new ReasonerFactory();
      return (OWLReasonerFactory)
          Proxy.newProxyInstance(
              LoadCounts.class.getClassLoader(),
              new Class<?>[] {OWLReasonerFactory.class},
              (proxy, method, args) -> {
                Object result = method.invoke(hermit, args);
                if (result instanceof OWLReasoner reasoner) {
                  loads++;
                  return counted(reasoner);
                }
                return result;
              });
    }

    private OWLReasoner counted(OWLReasoner reasoner) {
      return (OWLReasoner)
          Proxy.newProxyInstance(
              LoadCounts.class.getClassLoader(),
              new Class<?>[] {OWLReasoner.class},
              (proxy, method, args) -> {
                if (method.getName().equals("isSatisfiable")) {
                  checks++;
                }
                return method.invoke(reasoner, args);
              });
    }
  }
}
