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

/// How long one question about a concept takes in each closure: does the most specific kind of
/// a chain usually have the property of the most general kind? Each run starts from the saved
/// ranking, so ranking time is not counted, and nothing is remembered between runs.
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Fork(3)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
public class ConceptQuestionBenchmark {

  @Param({"10", "30"})
  public int kinds;

  @Param({"PREFERENTIAL", "RATIONAL", "BASIC_RELEVANT", "MINIMAL_RELEVANT", "LEXICOGRAPHIC"})
  public Closure closure;

  private KnowledgeBase knowledgeBase;
  private Ranking ranking;

  @Setup
  public void rankOnce() {
    knowledgeBase = Generated.taxonomy(kinds);
    try (var reasoner = DefeasibleReasoner.of(knowledgeBase)) {
      ranking = reasoner.ranking();
    }
  }

  @Benchmark
  public boolean ask() {
    try (var reasoner = DefeasibleReasoner.builder(knowledgeBase).ranking(ranking).build()) {
      return reasoner.entailsDefault(
          closure, Generated.cls("K" + (kinds - 1)), Generated.cls("Q0"));
    }
  }
}
