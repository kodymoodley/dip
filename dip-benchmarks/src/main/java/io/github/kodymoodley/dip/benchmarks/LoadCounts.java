package io.github.kodymoodley.dip.benchmarks;

import io.github.kodymoodley.dip.Closure;
import io.github.kodymoodley.dip.DefeasibleReasoner;
import io.github.kodymoodley.dip.KnowledgeBase;
import java.lang.reflect.Proxy;
import java.util.Set;
import java.util.function.Consumer;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerFactory;

/// Prints how many OWL reasoners DIP loads, and how many satisfiability checks it asks, for the
/// same scenarios as the benchmarks. Unlike times, these counts are exact, so a change that
/// should save classical checks can be compared before and after.
public final class LoadCounts {

  private LoadCounts() {}

  /// Prints one line per scenario.
  public static void main(String[] args) {
    System.out.printf("%-48s %8s %8s%n", "scenario", "loads", "checks");
    report("rank, 10 kinds", Generated.taxonomy(10), _ -> {});
    report("rank, 30 kinds", Generated.taxonomy(30), _ -> {});
    for (Closure closure : Closure.values()) {
      report(
          "concept question, 10 kinds, " + closure,
          Generated.taxonomy(10),
          r -> r.entailsDefault(closure, Generated.cls("K9"), Generated.cls("Q0")));
    }
    for (boolean linked : new boolean[] {false, true}) {
      for (int n : new int[] {4, 8}) {
        for (Closure closure : Set.of(Closure.RATIONAL, Closure.LEXICOGRAPHIC)) {
          report(
              "individual, " + n + (linked ? " linked, " : " unlinked, ") + closure,
              Generated.birds(n, linked),
              r ->
                  r.entailsInstanceInEveryExtension(
                      closure, Generated.individual(0), Generated.cls("HasWings")));
        }
      }
    }
  }

  private static void report(
      String scenario, KnowledgeBase knowledgeBase, Consumer<DefeasibleReasoner> question) {
    var counting = new Counting();
    try (var reasoner = DefeasibleReasoner.of(knowledgeBase, counting.factory())) {
      question.accept(reasoner);
    }
    System.out.printf("%-48s %8d %8d%n", scenario, counting.loads, counting.checks);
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
