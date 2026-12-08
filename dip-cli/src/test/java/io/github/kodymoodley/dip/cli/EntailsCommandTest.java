package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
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
    assertThat(result.err()).contains("SubClassOf, EquivalentTo or DisjointWith");
  }

  @Test
  void anUnknownNameIsReportedWithoutTheListOfExpectedNames() {
    var result = Dip.run("entails", penguins.toString(), "Penguin and Swims SubClassOf Bird");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err())
        .isEqualTo(
            "dip: Cannot read the class expression 'Penguin and Swims':"
                + " Encountered Swims at line 1 column 13.\n");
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
}
