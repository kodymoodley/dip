package io.github.kodymoodley.dip.benchmarks;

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

/// How long ranking takes for a chain of kinds (see [Generated#taxonomy]).
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Fork(3)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
public class RankingBenchmark {

  @Param({"10", "30", "50"})
  public int kinds;

  private KnowledgeBase knowledgeBase;

  @Setup
  public void generate() {
    knowledgeBase = Generated.taxonomy(kinds);
  }

  @Benchmark
  public Ranking rank() {
    try (var reasoner = DefeasibleReasoner.of(knowledgeBase)) {
      return reasoner.ranking();
    }
  }
}
