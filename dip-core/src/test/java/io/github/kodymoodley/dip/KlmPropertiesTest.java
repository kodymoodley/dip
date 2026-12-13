package io.github.kodymoodley.dip;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.semanticweb.owlapi.model.OWLClassExpression;

/// Checks on random knowledge bases that each closure has the KLM properties it should have, and
/// that the closures keep their strength order (docs/algorithms.md, Section 6.7).
///
/// - Every closure: Ref, LLE, RW and And.
/// - Preferential, rational and lexicographic closure also: Or, CM and Cut.
/// - Rational and lexicographic closure also: RM.
///
/// Relevant closure can fail Or, CM and RM; the test cases `relevant-fails-or` and
/// `relevant-fails-cm-rm` show it. Cut is not checked for relevant closure because RelC does
/// not claim it. A property whose premises never held would pass without testing anything, so
/// the test also requires that, in each closure, the premises of each of its properties held at
/// least once.
class KlmPropertiesTest {

  private static final int KNOWLEDGE_BASES = 30;
  private static final int QUESTIONS_PER_KNOWLEDGE_BASE = 3;

  /// The KLM properties checked here.
  enum Property {
    REF,
    LLE,
    RW,
    AND,
    OR,
    CM,
    CUT,
    RM
  }

  private static final Set<Property> EVERY_CLOSURE_PROPERTIES =
      EnumSet.of(Property.REF, Property.LLE, Property.RW, Property.AND);
  private static final Set<Property> PREFERENTIAL_PROPERTIES =
      EnumSet.of(
          Property.REF,
          Property.LLE,
          Property.RW,
          Property.AND,
          Property.OR,
          Property.CM,
          Property.CUT);
  private static final Set<Property> RATIONAL_PROPERTIES = EnumSet.allOf(Property.class);

  /// The three concepts C, D and E that the KLM properties are stated in.
  private record Question(OWLClassExpression c, OWLClassExpression d, OWLClassExpression e) {

    @Override
    public String toString() {
      return "C = %s, D = %s, E = %s".formatted(c, d, e);
    }
  }

  /// A closure together with one of the properties it should have.
  private record ClosureProperty(Closure closure, Property property) {}

  @Test
  void eachClosureHasItsKlmProperties() {
    var softly = new SoftAssertions();
    Map<ClosureProperty, Integer> premisesHeld = new HashMap<>();
    forEachQuestion((answers, question, seed) -> {
      for (Closure closure : Closure.values()) {
        for (Property property : propertiesOf(closure)) {
          Outcome outcome = check(property, closure, question, answers);
          if (outcome != Outcome.PREMISES_DO_NOT_HOLD) {
            premisesHeld.merge(new ClosureProperty(closure, property), 1, Integer::sum);
            softly
                .assertThat(outcome)
                .as("%s in %s, seed %d, %s", property, closure, seed, question)
                .isEqualTo(Outcome.HOLDS);
          }
        }
      }
    });
    softly.assertAll();
    for (Closure closure : Closure.values()) {
      for (Property property : propertiesOf(closure)) {
        assertThat(premisesHeld.getOrDefault(new ClosureProperty(closure, property), 0))
            .as("number of times the premises of %s held in %s", property, closure)
            .isPositive();
      }
    }
  }

  @Test
  void theClosuresKeepTheirStrengthOrder() {
    var softly = new SoftAssertions();
    forEachQuestion((answers, question, seed) -> {
      softly
          .assertThat(answers.inStrengthOrder(question.c(), question.d()))
          .as("C |~ D, seed %d, %s", seed, question)
          .isTrue();
      softly
          .assertThat(answers.inStrengthOrder(question.c(), question.e()))
          .as("C |~ E, seed %d, %s", seed, question)
          .isTrue();
    });
    softly.assertAll();
  }

  private interface QuestionVisitor {
    void visit(Answers answers, Question question, int seed);
  }

  /// Visits [#QUESTIONS_PER_KNOWLEDGE_BASE] random questions for each consistent knowledge base
  /// of [#KNOWLEDGE_BASES] random ones.
  private static void forEachQuestion(QuestionVisitor visitor) {
    for (int seed : RandomKnowledgeBases.seeds(KNOWLEDGE_BASES).toArray()) {
      var random = new Random(seed);
      var kb = KnowledgeBase.from(RandomKnowledgeBases.taxonomyOrMixed(seed, random));
      try (var reasoner = DefeasibleReasoner.of(kb)) {
        if (!reasoner.isConsistent()) {
          continue;
        }
        var answers = new Answers(reasoner);
        for (int q = 0; q < QUESTIONS_PER_KNOWLEDGE_BASE; q++) {
          var question =
              new Question(
                  RandomKnowledgeBases.leftSide(random, kb),
                  RandomKnowledgeBases.rightSide(random, kb),
                  RandomKnowledgeBases.rightSide(random, kb));
          visitor.visit(answers, question, seed);
        }
      }
    }
  }

  private static Set<Property> propertiesOf(Closure closure) {
    return switch (closure) {
      case PREFERENTIAL -> PREFERENTIAL_PROPERTIES;
      case RATIONAL, LEXICOGRAPHIC -> RATIONAL_PROPERTIES;
      case BASIC_RELEVANT, MINIMAL_RELEVANT -> EVERY_CLOSURE_PROPERTIES;
    };
  }

  /// What checking a property for one question found.
  private enum Outcome {
    HOLDS,
    FAILS,
    PREMISES_DO_NOT_HOLD
  }

  /// Whether the property's conclusion holds, when its premises hold.
  private static Outcome check(
      Property property, Closure closure, Question question, Answers answers) {
    OWLClassExpression c = question.c();
    OWLClassExpression d = question.d();
    OWLClassExpression e = question.e();
    boolean premises =
        switch (property) {
          case REF, LLE -> true;
          case RW -> answers.holds(closure, c, d);
          case AND, CM -> answers.holds(closure, c, d) && answers.holds(closure, c, e);
          case OR -> answers.holds(closure, c, e) && answers.holds(closure, d, e);
          case CUT -> answers.holds(closure, and(c, d), e) && answers.holds(closure, c, d);
          case RM -> answers.holds(closure, c, e) && !answers.holds(closure, c, Concepts.not(d));
        };
    if (!premises) {
      return Outcome.PREMISES_DO_NOT_HOLD;
    }
    boolean conclusion =
        switch (property) {
          case REF -> answers.holds(closure, c, c);
          case LLE ->
              answers.holds(closure, Concepts.not(Concepts.not(c)), d)
                  == answers.holds(closure, c, d);
          case RW -> answers.holds(closure, c, Concepts.or(List.of(d, e)));
          case AND -> answers.holds(closure, c, and(d, e));
          case OR -> answers.holds(closure, Concepts.or(List.of(c, d)), e);
          case CM, RM -> answers.holds(closure, and(c, d), e);
          case CUT -> answers.holds(closure, c, e);
        };
    return conclusion ? Outcome.HOLDS : Outcome.FAILS;
  }

  private static OWLClassExpression and(OWLClassExpression first, OWLClassExpression second) {
    return Concepts.and(List.of(first, second));
  }

  /// The reasoner's answers, each computed once.
  private static final class Answers {

    private record Query(Closure closure, OWLClassExpression sub, OWLClassExpression sup) {}

    private final DefeasibleReasoner reasoner;
    private final Map<Query, Boolean> answers = new HashMap<>();

    Answers(DefeasibleReasoner reasoner) {
      this.reasoner = reasoner;
    }

    boolean holds(Closure closure, OWLClassExpression sub, OWLClassExpression sup) {
      var query = new Query(closure, sub, sup);
      Boolean known = answers.get(query);
      if (known != null) {
        return known;
      }
      boolean answer = reasoner.entailsDefault(closure, sub, sup);
      answers.put(query, answer);
      return answer;
    }

    /// True when no closure says yes while a stronger one says no.
    boolean inStrengthOrder(OWLClassExpression sub, OWLClassExpression sup) {
      boolean weakerHolds = false;
      for (Closure closure : Closure.values()) {
        boolean holds = holds(closure, sub, sup);
        if (weakerHolds && !holds) {
          return false;
        }
        weakerHolds = holds;
      }
      return true;
    }
  }
}
