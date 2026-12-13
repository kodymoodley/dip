package io.github.kodymoodley.dip;

import static io.github.kodymoodley.dip.Owl.cls;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.semanticweb.owlapi.model.OWLClass;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLObjectComplementOf;
import org.semanticweb.owlapi.model.OWLObjectIntersectionOf;
import org.semanticweb.owlapi.model.OWLObjectUnionOf;
import org.semanticweb.owlapi.model.OWLSubClassOfAxiom;

/// Checks preferential, rational and lexicographic closure against their semantics, on knowledge
/// bases without roles over three classes, where a model is a ranking of the eight ways an
/// element can be in or out of each class (the worlds). Nothing here shares code or a classical
/// reasoner with the library or the reference reasoner:
///
/// - Preferential closure: what holds in every ranked model. Lehmann and Magidor (1992) showed
///   that this is the preferential closure.
/// - Rational closure: what holds in the ranked model in which every world is as low as it can
///   be (Giordano et al. 2015; Booth and Paris 1998). The test also checks that this model is a
///   model of the knowledge base.
/// - Lexicographic closure: the minimal worlds of the left side, where a world is lower when it
///   violates fewer defaults of the highest rank, then of the next, and so on (Lehmann 1995).
///   The ranks of the defaults come from the rational closure model above.
///
/// A ranking is written as one bit mask of worlds per level, from level 0 up; worlds on no level
/// have infinite rank, that is, cannot hold.
class PropositionalSemanticsTest {

  private static final List<OWLClass> ATOMS = List.of(cls("A"), cls("B"), cls("C"));
  private static final int WORLDS = 1 << ATOMS.size();
  private static final int ALL_WORLDS = (1 << WORLDS) - 1;
  private static final int KNOWLEDGE_BASES = 100;
  private static final int QUESTIONS = 8;

  static IntStream seeds() {
    return RandomKnowledgeBases.seeds(KNOWLEDGE_BASES);
  }

  @ParameterizedTest(name = "seed {0}")
  @MethodSource("seeds")
  void theClosuresAgreeWithTheirSemantics(int seed) {
    var random = new Random(seed);
    List<OWLSubClassOfAxiom> strict = new ArrayList<>();
    for (int i = random.nextInt(2); i > 0; i--) {
      strict.add(Owl.sub(formula(random, 2), formula(random, 2)));
    }
    // Half the knowledge bases have simple defaults `A ⊑~ B` or `A ⊑~ ¬B`, which often share
    // their left side; that is where lexicographic closure differs from rational closure.
    boolean simple = seed % 2 == 0;
    List<Default> defaults = new ArrayList<>();
    for (int i = 2 + random.nextInt(4); i > 0; i--) {
      defaults.add(
          simple
              ? new Default(formula(random, 0), literal(random))
              : new Default(formula(random, 2), formula(random, 2)));
    }
    var semantics = new Semantics(strict, defaults);
    var softly = new SoftAssertions();
    try (var reasoner =
        DefeasibleReasoner.of(KnowledgeBase.of(Set.copyOf(strict), defaults, Set.of()))) {
      softly.assertThat(reasoner.isConsistent()).as("consistent").isEqualTo(semantics.hasModel());
      if (semantics.hasModel()) {
        for (int q = 0; q < QUESTIONS; q++) {
          Default denied = RandomKnowledgeBases.pick(random, defaults);
          OWLClassExpression sub =
              simple
                  ? Owl.and(denied.antecedent(), Owl.not(denied.consequent()))
                  : leftSide(random, defaults);
          OWLClassExpression sup =
              random.nextBoolean()
                  ? RandomKnowledgeBases.pick(random, defaults).consequent()
                  : formula(random, 2);
          softly
              .assertThat(reasoner.entailsDefault(Closure.PREFERENTIAL, sub, sup))
              .as("%s |~ %s in preferential closure", sub, sup)
              .isEqualTo(semantics.preferential(sub, sup));
          softly
              .assertThat(reasoner.entailsDefault(Closure.RATIONAL, sub, sup))
              .as("%s |~ %s in rational closure", sub, sup)
              .isEqualTo(semantics.rational(sub, sup));
          softly
              .assertThat(reasoner.entailsDefault(Closure.LEXICOGRAPHIC, sub, sup))
              .as("%s |~ %s in lexicographic closure", sub, sup)
              .isEqualTo(semantics.lexicographic(sub, sup));
        }
      }
    }
    softly.assertAll();
  }

  /// A left side that is often exceptional: the antecedent of a default together with another
  /// antecedent or with a random class expression, or just a random class expression.
  private static OWLClassExpression leftSide(Random random, List<Default> defaults) {
    OWLClassExpression antecedent = RandomKnowledgeBases.pick(random, defaults).antecedent();
    return switch (random.nextInt(3)) {
      case 0 -> Owl.and(antecedent, RandomKnowledgeBases.pick(random, defaults).antecedent());
      case 1 -> Owl.and(antecedent, formula(random, 1));
      default -> formula(random, 2);
    };
  }

  /// One of the three classes or its complement.
  private static OWLClassExpression literal(Random random) {
    OWLClassExpression atom = formula(random, 0);
    return random.nextBoolean() ? atom : Owl.not(atom);
  }

  /// A random class expression over the three classes, at most `depth` operators deep.
  private static OWLClassExpression formula(Random random, int depth) {
    if (depth == 0 || random.nextInt(3) == 0) {
      return ATOMS.get(random.nextInt(ATOMS.size()));
    }
    return switch (random.nextInt(3)) {
      case 0 -> Owl.not(formula(random, depth - 1));
      case 1 -> Owl.and(formula(random, depth - 1), formula(random, depth - 1));
      default -> Owl.or(formula(random, depth - 1), formula(random, depth - 1));
    };
  }

  /// The worlds in which the class expression holds, as a bit mask. World w puts an element in
  /// class i exactly when bit i of w is set.
  private static int worldsOf(OWLClassExpression concept) {
    return switch (concept) {
      case OWLClass c when c.isOWLThing() -> ALL_WORLDS;
      case OWLClass c when c.isOWLNothing() -> 0;
      case OWLClass c -> {
        int atom = ATOMS.indexOf(c);
        int mask = 0;
        for (int w = 0; w < WORLDS; w++) {
          if ((w & (1 << atom)) != 0) {
            mask |= 1 << w;
          }
        }
        yield mask;
      }
      case OWLObjectComplementOf n -> ALL_WORLDS & ~worldsOf(n.getOperand());
      case OWLObjectIntersectionOf i ->
          i.getOperandsAsList().stream()
              .mapToInt(PropositionalSemanticsTest::worldsOf)
              .reduce(ALL_WORLDS, (a, b) -> a & b);
      case OWLObjectUnionOf u ->
          u.getOperandsAsList().stream()
              .mapToInt(PropositionalSemanticsTest::worldsOf)
              .reduce(0, (a, b) -> a | b);
      default -> throw new IllegalArgumentException("Not propositional: " + concept);
    };
  }

  /// Every ranked model of one knowledge base, and the answers they give.
  private static final class Semantics {

    /// The worlds that the strict axioms allow.
    private final int allowed;

    /// For each default, the worlds of its left side and of its right side.
    private final int[] antecedents;

    private final int[] consequents;

    /// Every ranked model, as levels of worlds.
    private final List<int[]> models = new ArrayList<>();

    /// The rational closure model: each world on the lowest level it has in any model.
    private final int[] least;

    Semantics(List<OWLSubClassOfAxiom> strict, List<Default> defaults) {
      int worlds = ALL_WORLDS;
      for (OWLSubClassOfAxiom axiom : strict) {
        worlds &= ~worldsOf(axiom.getSubClass()) | worldsOf(axiom.getSuperClass());
      }
      allowed = worlds;
      antecedents = defaults.stream().mapToInt(d -> worldsOf(d.antecedent())).toArray();
      consequents = defaults.stream().mapToInt(d -> worldsOf(d.consequent())).toArray();
      enumerate(new ArrayList<>(), allowed);
      least = leastModel();
    }

    boolean hasModel() {
      return !models.isEmpty();
    }

    boolean preferential(OWLClassExpression sub, OWLClassExpression sup) {
      int left = worldsOf(sub);
      int right = worldsOf(sup);
      return models.stream().allMatch(levels -> holds(levels, left, right));
    }

    boolean rational(OWLClassExpression sub, OWLClassExpression sup) {
      return holds(least, worldsOf(sub), worldsOf(sup));
    }

    /// The minimal left-side worlds under Lehmann's order, among the worlds allowed once the
    /// defaults of infinite rank are made strict.
    boolean lexicographic(OWLClassExpression sub, OWLClassExpression sup) {
      int[] ranks = defaultRanks();
      int possible = allowed;
      for (int d = 0; d < ranks.length; d++) {
        if (ranks[d] < 0) {
          possible &= ~antecedents[d] | consequents[d];
        }
      }
      int left = worldsOf(sub) & possible;
      int right = worldsOf(sup);
      int[] best = null;
      int bestWorlds = 0;
      for (int w = 0; w < WORLDS; w++) {
        if ((left & (1 << w)) == 0) {
          continue;
        }
        int[] violations = violations(w, ranks);
        int order = best == null ? -1 : Arrays.compare(violations, best);
        if (order < 0) {
          best = violations;
          bestWorlds = 1 << w;
        } else if (order == 0) {
          bestWorlds |= 1 << w;
        }
      }
      return (bestWorlds & ~right) == 0;
    }

    /// The number of finite-ranked defaults the world violates on each rank, from the highest
    /// rank down, so that comparing the arrays compares the worlds.
    private int[] violations(int world, int[] ranks) {
      int top = Arrays.stream(ranks).max().orElse(0);
      int[] counts = new int[top + 1];
      for (int d = 0; d < ranks.length; d++) {
        boolean violated =
            (antecedents[d] & (1 << world)) != 0 && (consequents[d] & (1 << world)) == 0;
        if (ranks[d] >= 0 && violated) {
          counts[top - ranks[d]]++;
        }
      }
      return counts;
    }

    /// The rank of each default in the rational closure model: the lowest level of a world of
    /// its left side, or -1 for infinite when it has none.
    private int[] defaultRanks() {
      int[] ranks = new int[antecedents.length];
      for (int d = 0; d < antecedents.length; d++) {
        ranks[d] = lowestLevel(least, antecedents[d]);
      }
      return ranks;
    }

    /// Whether `left |~ right` holds: no world of the left side has a finite rank, or its lowest
    /// ones are all on the right side.
    private static boolean holds(int[] levels, int left, int right) {
      for (int level : levels) {
        if ((level & left) != 0) {
          return (level & left & ~right) == 0;
        }
      }
      return true;
    }

    private static int lowestLevel(int[] levels, int worlds) {
      for (int i = 0; i < levels.length; i++) {
        if ((levels[i] & worlds) != 0) {
          return i;
        }
      }
      return -1;
    }

    private boolean isModel(int[] levels) {
      for (int d = 0; d < antecedents.length; d++) {
        if (!holds(levels, antecedents[d], consequents[d])) {
          return false;
        }
      }
      return true;
    }

    /// Every way to put some of the remaining worlds on the next level, keeping the rankings
    /// that are models. A ranking with no level is not a model: something must exist.
    private void enumerate(List<Integer> levels, int remaining) {
      if (!levels.isEmpty()) {
        int[] ranking = levels.stream().mapToInt(Integer::intValue).toArray();
        if (isModel(ranking)) {
          models.add(ranking);
        }
      }
      for (int next = remaining; next != 0; next = (next - 1) & remaining) {
        levels.add(next);
        enumerate(levels, remaining & ~next);
        levels.removeLast();
      }
    }

    /// Each world on the lowest level it has in any model. Checked to be a model itself.
    private int[] leastModel() {
      if (models.isEmpty()) {
        return new int[0];
      }
      int[] levelOf = new int[WORLDS];
      Arrays.fill(levelOf, Integer.MAX_VALUE);
      for (int[] levels : models) {
        for (int w = 0; w < WORLDS; w++) {
          int level = lowestLevel(levels, 1 << w);
          if (level >= 0) {
            levelOf[w] = Math.min(levelOf[w], level);
          }
        }
      }
      int top = Arrays.stream(levelOf).filter(l -> l != Integer.MAX_VALUE).max().orElse(0);
      int[] levels = new int[top + 1];
      for (int w = 0; w < WORLDS; w++) {
        if (levelOf[w] != Integer.MAX_VALUE) {
          levels[levelOf[w]] |= 1 << w;
        }
      }
      assertThat(isModel(levels)).as("the least ranking is a model").isTrue();
      return levels;
    }
  }
}
