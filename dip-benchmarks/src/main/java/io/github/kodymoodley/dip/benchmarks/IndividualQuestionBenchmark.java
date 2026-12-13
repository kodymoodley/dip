package io.github.kodymoodley.dip.benchmarks;

import io.github.kodymoodley.dip.Closure;
import io.github.kodymoodley.dip.DefeasibleReasoner;
import io.github.kodymoodley.dip.KnowledgeBase;
import io.github.kodymoodley.dip.Ranking;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/// How long one question about an individual takes: does the first individual presumably have
/// wings? The individuals are penguins and fish (see [Generated#birds]), either unlinked or each
/// eating the next. Each run starts from the saved ranking, and nothing is remembered between
/// runs.
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Fork(3)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
public class IndividualQuestionBenchmark {

  @Param({"4", "6", "8"})
  public int individuals;

  @Param({"false", "true"})
  public boolean linked;

  @Param({"RATIONAL", "LEXICOGRAPHIC"})
  public Closure closure;

  private KnowledgeBase knowledgeBase;
  private Ranking ranking;

  @Setup
  public void rankOnce() {
    knowledgeBase = Generated.birds(individuals, linked);
    try (var reasoner = DefeasibleReasoner.of(knowledgeBase)) {
      ranking = reasoner.ranking();
    }
  }

  @Benchmark
  public boolean ask() {
    try (var reasoner = DefeasibleReasoner.builder(knowledgeBase).ranking(ranking).build()) {
      return reasoner.entailsInstanceInEveryExtension(
          closure, Generated.individual(0), Generated.cls("HasWings"));
    }
  }
}
