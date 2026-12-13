package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EntailsCommandTest {

  @TempDir Path folder;
  private Path penguins;

  @BeforeEach
  void writeOntology() {
    penguins = Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS);
  }

  @Test
  void withoutAClosureEveryClosureIsAnswered() {
    var result = Dip.run("entails", penguins.toString(), "Penguin SubClassOf HasWings");
    assertThat(result.status()).isZero();
    assertThat(result.out())
        .isEqualTo(
            """
            Penguin SubClassOf HasWings
              strict            no
              preferential      no
              rational          no
              basic relevant    yes
              minimal relevant  yes
              lexicographic     yes
            """);
    assertThat(result.err()).isEmpty();
  }

  @Test
  void onlyTheChosenClosuresAreAnsweredOnceEachWeakestFirst() {
    var result =
        Dip.run(
            "entails",
            penguins.toString(),
            "Penguin SubClassOf HasWings",
            "--closure",
            "lexicographic",
            "-c",
            "RATIONAL",
            "-c",
            "lexicographic");
    assertThat(result.out())
        .isEqualTo(
            """
            Penguin SubClassOf HasWings
              strict         no
              rational       no
              lexicographic  yes
            """);
  }

  @Test
  void aStrictSubsumptionHoldsStrictly() {
    var result =
        Dip.run("entails", penguins.toString(), "Penguin SubClassOf Bird", "-c", "rational");
    assertThat(result.out()).contains("strict    yes").contains("rational  yes");
  }

  @Test
  void theKeywordCanBeWrittenInAnyCapitalisation() {
    var asProtegeWritesIt = Dip.run("entails", penguins.toString(), "Penguin SubClassOf HasWings");
    var inSmallLetters = Dip.run("entails", penguins.toString(), "Penguin subClassOf HasWings");
    assertThat(inSmallLetters.out()).isEqualTo(asProtegeWritesIt.out());
  }

  @Test
  void equivalenceIsAskedAsTheDefaultThatDefeasibleEquivalenceGives() {
    var equivalent = Dip.run("entails", penguins.toString(), "Penguin EquivalentTo Bird");
    var asDefault =
        Dip.run("entails", penguins.toString(), "Penguin or Bird SubClassOf Penguin and Bird");
    assertThat(equivalent.out()).startsWith("Penguin EquivalentTo Bird\n");
    assertThat(answers(equivalent.out())).isEqualTo(answers(asDefault.out()));
  }

  /// Penguins are birds, so `Penguin SubClassOf not Bird` holds in no closure. Disjointness
  /// asks about typical instances of either class instead, and a typical bird is not a penguin.
  @Test
  void disjointnessIsAskedAsTheDefaultThatDefeasibleDisjointnessGives() {
    var disjoint = Dip.run("entails", penguins.toString(), "Penguin DisjointWith Bird");
    var asDefault =
        Dip.run(
            "entails", penguins.toString(), "Penguin or Bird SubClassOf not (Penguin and Bird)");
    assertThat(disjoint.out()).startsWith("Penguin DisjointWith Bird\n");
    assertThat(answers(disjoint.out())).isEqualTo(answers(asDefault.out()));
    assertThat(disjoint.out()).contains("preferential      yes").contains("lexicographic     yes");
  }

  @Test
  void aQuestionWithoutAKeywordIsRejected() {
    var result = Dip.run("entails", penguins.toString(), "Penguin Flies");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .contains("Expected a question such as 'C SubClassOf D'")
        .contains("'a Type C' or 'a r b'");
  }

  @Test
  void anUnknownNameIsReportedWithoutTheListOfExpectedNames() {
    var result = Dip.run("entails", penguins.toString(), "Penguin and Swims SubClassOf Bird");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .isEqualTo(
            "dip: Cannot read the class expression 'Penguin and Swims':"
                + " the ontology has no class or object property named Swims (column 13)\n");
  }

  @Test
  void anInconsistentOntologyIsReportedInsteadOfAnswered() {
    Path inconsistent =
        Dip.ontology(
            folder,
            "inconsistent.ofn",
            """
            SubClassOf(:Penguin :Bird)
            ClassAssertion(:Penguin :tweety)
            ClassAssertion(ObjectComplementOf(:Bird) :tweety)
            """);
    var result = Dip.run("entails", inconsistent.toString(), "Penguin SubClassOf Bird");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.out()).isEmpty();
    assertThat(result.err()).contains("The ontology is inconsistent").contains("dip rank");
  }

  @Test
  void anUnknownClosureIsAUsageError() {
    var result =
        Dip.run("entails", penguins.toString(), "Penguin SubClassOf Bird", "-c", "skeptical");
    assertThat(result.status()).isEqualTo(2);
    assertThat(result.err()).contains("'skeptical' is not a closure");
  }

  /// The lines of the output after the question.
  private static String answers(String out) {
    return out.substring(out.indexOf('\n') + 1);
  }

  @Test
  void aQuestionWithNothingOnOneSideSaysWhichSide() {
    var result = Dip.run("entails", penguins.toString(), "Penguin SubClassOf ");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("The question has no class on the right of SubClassOf");
  }

  /// Friends: Kody is a friend of Mary; nobody is a friend of a lonely person, and John is
  /// lonely.
  private static final String FRIENDS =
      """
      Declaration(ObjectProperty(:friendOf))
      SubClassOf(:Lonely ObjectAllValuesFrom(ObjectInverseOf(:friendOf) owl:Nothing))
      SubClassOf(Annotation(dip:defeasible "true") :Person :Friendly)
      ClassAssertion(:Person :kody)
      ClassAssertion(:Person :mary)
      ClassAssertion(:Lonely :john)
      ObjectPropertyAssertion(:friendOf :kody :mary)
      """;

  @Test
  void aClassAssertionIsAnsweredAsTheInstanceCommandAnswersIt() {
    var asAxiom = Dip.run("entails", penguins.toString(), "tweety Type HasWings");
    var asInstance = Dip.run("instance", penguins.toString(), "tweety", "HasWings");
    assertThat(asAxiom.status()).isZero();
    assertThat(asAxiom.out()).isEqualTo(asInstance.out());
  }

  @Test
  void aRoleAssertionIsAskedAsMembershipOfTheClassOfThingsLinkedToTheOther() {
    Path friends = Dip.ontology(folder, "friends.ofn", FRIENDS);
    var asAxiom = Dip.run("entails", friends.toString(), "kody friendOf mary");
    var asInstance = Dip.run("instance", friends.toString(), "kody", "friendOf value mary");
    assertThat(asAxiom.out()).startsWith("kody friendOf mary\n");
    assertThat(answers(asAxiom.out())).isEqualTo(answers(asInstance.out()));
    assertThat(asAxiom.out()).contains("strict            yes");
  }

  @Test
  void aRoleAssertionThatDoesNotFollowIsAnsweredNo() {
    Path friends = Dip.ontology(folder, "friends.ofn", FRIENDS);
    var result = Dip.run("entails", friends.toString(), "kody friendOf john", "-c", "rational");
    assertThat(result.out()).contains("rational  no                  no");
  }

  @Test
  void disjointnessOfSeveralClassesHoldsWhenItHoldsForEveryPair() {
    var all = Dip.run("entails", penguins.toString(), "DisjointClasses: Penguin, Bird, HasWings");
    List<String> pairs =
        List.of(
            "Penguin DisjointWith Bird",
            "Penguin DisjointWith HasWings",
            "Bird DisjointWith HasWings");
    List<String> lines = answers(all.out()).lines().toList();
    assertThat(all.out()).startsWith("DisjointClasses: Penguin, Bird, HasWings\n");
    for (int row = 0; row < lines.size(); row++) {
      boolean everyPair = true;
      for (String pair : pairs) {
        List<String> pairLines =
            answers(Dip.run("entails", penguins.toString(), pair).out()).lines().toList();
        everyPair &= pairLines.get(row).endsWith("yes");
      }
      assertThat(lines.get(row)).as(lines.get(row)).endsWith(everyPair ? "yes" : "no");
    }
  }

  @Test
  void equivalenceOfSeveralClassesIsAskedAsTheDefaultThatDefeasibleEquivalenceGives() {
    var all = Dip.run("entails", penguins.toString(), "equivalentclasses: Penguin, Bird, HasWings");
    var asDefault =
        Dip.run(
            "entails",
            penguins.toString(),
            "Penguin or Bird or HasWings SubClassOf Penguin and Bird and HasWings");
    assertThat(all.out()).startsWith("EquivalentClasses: ");
    assertThat(answers(all.out())).isEqualTo(answers(asDefault.out()));
  }

  @Test
  void commasInsideBracesBelongToTheClassExpression() {
    Path two = Dip.ontology(folder, "two.ofn", Dip.PENGUINS + "ClassAssertion(:Penguin :opus)\n");
    var result = Dip.run("entails", two.toString(), "DisjointClasses: {tweety, opus}, Flies");
    assertThat(result.status()).isZero();
    assertThat(result.out()).startsWith("{opus , tweety} DisjointWith Flies\n");
  }

  @Test
  void aListWithOneClassIsRejected() {
    var result = Dip.run("entails", penguins.toString(), "DisjointClasses: Penguin");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("at least two classes");
  }

  @Test
  void aRoleAssertionWithAnUnknownPropertyIsRejected() {
    var result = Dip.run("entails", penguins.toString(), "tweety likes tweety");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).contains("no object property named likes");
  }

  @Test
  void preferentialClosureIsAUsageErrorForAQuestionAboutAnIndividual() {
    var result = Dip.run("entails", penguins.toString(), "tweety Type Bird", "-c", "preferential");
    assertThat(result.status()).isEqualTo(2);
  }
}
