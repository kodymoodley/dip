package io.github.kodymoodley.dip.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstanceCommandTest {

  @TempDir Path folder;
  private Path penguins;

  @BeforeEach
  void writeOntology() {
    penguins = Dip.ontology(folder, "penguins.ofn", Dip.PENGUINS);
  }

  @Test
  void withoutAClosureEveryClosureForIndividualsIsAnswered() {
    var result = Dip.run("instance", penguins.toString(), "tweety", "HasWings");
    assertThat(result.status()).isZero();
    assertThat(result.out())
        .isEqualTo(
            """
            tweety Type HasWings
                                in every extension  in some extension
              strict            no                  no
              rational          no                  no
              basic relevant    yes                 yes
              minimal relevant  yes                 yes
              lexicographic     yes                 yes
            """);
  }

  @Test
  void onlyTheChosenClosuresAreAnswered() {
    var result =
        Dip.run("instance", penguins.toString(), "tweety", "not Flies", "-c", "minimal-relevant");
    assertThat(result.out())
        .isEqualTo(
            """
            tweety Type not (Flies)
                                in every extension  in some extension
              strict            no                  no
              minimal relevant  yes                 yes
            """);
  }

  /// Linked individuals: when the penguin a goes first, its default about what it eats stops b
  /// from swimming (test case `abox-strength-order-fails`).
  @Test
  void anAnswerCanHoldInSomeExtensionsButNotInEvery() {
    Path linked =
        Dip.ontology(
            folder,
            "linked.ofn",
            """
            SubClassOf(:Penguin :Bird)
            SubClassOf(Annotation(dip:defeasible "true") :Bird :Flies)
            SubClassOf(Annotation(dip:defeasible "true") :Bird ObjectAllValuesFrom(:eats ObjectComplementOf(:Swims)))
            SubClassOf(Annotation(dip:defeasible "true") :Fish :Swims)
            SubClassOf(Annotation(dip:defeasible "true") :Penguin ObjectComplementOf(:Flies))
            ClassAssertion(:Penguin :a)
            ClassAssertion(:Fish :b)
            ObjectPropertyAssertion(:eats :a :b)
            """);
    var result = Dip.run("instance", linked.toString(), "b", "Swims", "-c", "lexicographic");
    assertThat(result.out()).contains("lexicographic  no                  yes");
  }

  @Test
  void preferentialClosureIsAUsageErrorForIndividuals() {
    var result =
        Dip.run("instance", penguins.toString(), "tweety", "Bird", "--closure", "preferential");
    assertThat(result.status()).isEqualTo(2);
    assertThat(result.err()).contains("preferential closure has no procedure");
  }

  @Test
  void anUnknownIndividualIsReported() {
    var result = Dip.run("instance", penguins.toString(), "opus", "Bird");
    assertThat(result.status()).isEqualTo(1);
    assertThat(result.err()).isEqualTo("dip: The ontology has no individual named opus\n");
  }

  /// Role assertions are asked as classes with a nominal: Kody is a friend of Mary when Kody is
  /// in `friendOf value mary`. Nobody is a friend of a lonely person, and John is lonely.
  @Test
  void roleAssertionsAreAskedAsClassesThatNameTheOtherIndividual() {
    Path friends =
        Dip.ontology(
            folder,
            "friends.ofn",
            """
            Declaration(ObjectProperty(:friendOf))
            SubClassOf(:Lonely ObjectAllValuesFrom(ObjectInverseOf(:friendOf) owl:Nothing))
            SubClassOf(Annotation(dip:defeasible "true") :Person :Friendly)
            ClassAssertion(:Person :kody)
            ClassAssertion(:Person :mary)
            ClassAssertion(:Lonely :john)
            ObjectPropertyAssertion(:friendOf :kody :mary)
            """);
    assertThat(Dip.run("instance", friends.toString(), "kody", "friendOf value mary").out())
        .contains("lexicographic     yes                 yes");
    assertThat(Dip.run("instance", friends.toString(), "kody", "not (friendOf value john)").out())
        .contains("strict            yes                 yes")
        .contains("rational          yes                 yes");
  }
}
