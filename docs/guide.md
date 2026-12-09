# DIP guide

How to use DIP from Java and from the command line. What each closure computes is in
[the specification](algorithms.md). The [API documentation](https://kodymoodley.github.io/dip/api/)
describes every public class and method of the library.

## Marking an axiom as defeasible

Annotate the axiom with `http://cair.org.za/defeasible` and the value `true` (`1`, `True`
and `TRUE` work too):

```
SubClassOf(Annotation(<http://cair.org.za/defeasible> "true"^^xsd:boolean) :Bird :Flies)
```

`DisjointClasses` and `EquivalentClasses` can be marked the same way (see
[the specification](algorithms.md), Section 2).

## Using the library

```java
OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
OWLOntology ontology = manager.loadOntologyFromOntologyDocument(new File("birds.owl"));
OWLDataFactory df = manager.getOWLDataFactory();
OWLClass penguin = df.getOWLClass("http://example.org/birds#Penguin");
OWLClass flies = df.getOWLClass("http://example.org/birds#Flies");
OWLNamedIndividual tweety = df.getOWLNamedIndividual("http://example.org/birds#tweety");

try (DefeasibleReasoner reasoner = DefeasibleReasoner.of(KnowledgeBase.from(ontology))) {
  if (reasoner.isConsistent()) {
    // Do typical penguins fly, in rational closure?
    boolean penguinsFly = reasoner.entailsDefault(Closure.RATIONAL, penguin, flies);
    // Does Tweety presumably fly, in rational closure?
    boolean tweetyFlies =
        reasoner.entailsInstanceInEveryExtension(Closure.RATIONAL, tweety, flies);
  }
}
```

An answer about an individual comes from the extensions of the assertions: each one adds, for
every individual in turn, the defaults that the closure gives it. When individuals are linked by
roles, the order matters, and there can be several extensions. `entailsInstanceInEveryExtension`
is the usual answer; `entailsInstanceInSomeExtension` and `extensions` help to explain it. See
[the specification](algorithms.md), Section 7.

`entails(closure, axiom)` asks any of these questions as one OWLAPI axiom:

```java
// Are penguins, kiwis and ostriches typically disjoint, in lexicographic closure?
reasoner.entails(Closure.LEXICOGRAPHIC, df.getOWLDisjointClassesAxiom(penguin, kiwi, ostrich));
// Does Tweety presumably not fly, in rational closure?
reasoner.entails(
    Closure.RATIONAL, df.getOWLClassAssertionAxiom(df.getOWLObjectComplementOf(flies), tweety));
```

It takes `SubClassOf`, `EquivalentClasses` and `DisjointClasses` axioms, which ask whether
every default the axiom would give as a defeasible axiom follows, and `ClassAssertion` and
`ObjectPropertyAssertion` axioms, which ask about the individual in every extension.

`DefeasibleReasoner.of(knowledgeBase, reasonerFactory)` uses another OWL reasoner instead of
HermiT.

## Saving a ranking

Ranking the knowledge base takes many classical checks. Save the ranking once and use it again until the
strict axioms or the defaults change:

```java
KnowledgeBase kb = KnowledgeBase.from(ontology);
Path file = Path.of("birds-ranking.ofn");
try (DefeasibleReasoner reasoner = DefeasibleReasoner.of(kb)) {
  SavedRanking.save(kb, reasoner.ranking(), file);
}

// Later, for example in another run:
try (DefeasibleReasoner reasoner = DefeasibleReasoner.of(kb, SavedRanking.load(kb, file))) {
  // ...
} catch (RankingMismatchException e) {
  // The ontology has changed since the ranking was saved: rank it again.
}
```

The saved ranking is a separate small ontology; your ontology is not changed. It holds a
fingerprint of the knowledge base, and `load` refuses a ranking saved for a different one. See
[the ranking file format](ranking-format.md).

## Using the command-line tool

Download `dip.jar` from the [releases page](https://github.com/kodymoodley/dip/releases), or
build it with `./mvnw package`, which makes `dip-cli/target/dip.jar`. It is a single jar that
holds everything the tool needs, together with the licences of the libraries in it. It needs
Java 25 or later. Then:

```sh
java -jar dip.jar rank birds.owl
java -jar dip.jar entails birds.owl "Penguin SubClassOf not Flies"
java -jar dip.jar entails birds.owl "DisjointClasses: Penguin, Ostrich, Kiwi"
java -jar dip.jar entails birds.owl "tweety Type not Flies"
java -jar dip.jar instance birds.owl tweety "not Flies"
```

```
$ java -jar dip.jar entails birds.owl "Penguin SubClassOf HasWings"
Penguin SubClassOf HasWings
  strict            no
  preferential      no
  rational          no
  basic relevant    yes
  minimal relevant  yes
  lexicographic     yes
```

- Questions and answers are written as Protégé writes axioms, in Manchester syntax with the
  short names of the ontology. `entails` takes one axiom:
  - `C SubClassOf D` (do typical instances of C belong to D?), `C EquivalentTo D` and
    `C DisjointWith D`, where C and D can be any class expressions;
  - `EquivalentClasses: C, D, E` and `DisjointClasses: C, D, E` for more than two classes. The
    answer is yes when every default the axiom stands for follows;
  - `a Type C` (does the individual a belong to C?) and `a r b` (is a linked to b by the
    object property r?). These are answered like `instance a C` and `instance a "r value b"`.

  The keywords can be written in any capitalisation.
- When two entities of the same kind have the same short name, write a prefixed name with a
  prefix that the ontology file declares, such as `a:Bird`, or the full IRI in angle brackets,
  such as `<http://example.org/a#Bird>`. The tool refuses the short name and lists the ways to
  write each entity, and its output uses them too.
- An ontology file can be in any format OWLAPI reads. When its name ends in `.ofn`, `.owx`,
  `.ttl`, `.omn` or `.obo`, only the parser for that format is used, so a mistake is reported
  with its line and column. Otherwise every parser is tried, and a file that only the OBO parser
  accepts is refused, because that parser also accepts files that are cut off. A file with no
  axioms is refused too, and so is an ontology whose imports cannot be loaded.
- Questions about individuals take longer as more individuals are linked to each other by
  role assertions: the work grows quickly with the number of individuals in a linked group.
  Individuals that are not linked are handled one group at a time and cost little. When the
  ontology uses nominals (`{a}` or `r value a`), all individuals form one group.
- `dip COMMAND --help` describes each command.
- Every closure is answered unless you choose some with `--closure` (`-c`), for example
  `-c rational -c lexicographic`. The `strict` line says whether the answer follows without
  defaults.
- For a question about an individual, from `instance` or from `entails`, the tool gives, for
  each closure, whether the answer holds in every extension of the assertions, which is the
  usual answer, and whether it holds in at least one. Preferential closure has no procedure for
  individuals, so it is left out, and choosing it with `--closure` is an error.
- `--ranking FILE` saves the ranking and uses it on later runs, so the ontology is not ranked
  every time. When the ontology changes, the tool notices, ranks it again and replaces the file.
  A file that is not a saved ranking is never overwritten.
- The exit status is 0 when the question was answered (yes or no), 1 when it could not be
  answered, for example because the ontology is inconsistent, and 2 when the command line is
  wrong.

## Choosing a classical reasoner

DIP reduces every defeasible question to classical entailment checks, so it can work with any
OWL reasoner (any OWLAPI `OWLReasonerFactory`) that is sound and complete for the checks it
asks. HermiT is the default and is recommended for OWL 2 DL.

The checks use negation and disjunction even when your ontology does not, so the reasoner must
be complete for at least ALC plus whatever your ontology uses. An EL-only reasoner such as ELK
is not enough. DIP asks each reasoner a few basic questions before using it and refuses one that
answers wrongly, but passing them does not prove completeness. A reasoner that also handles
nominals (`ObjectOneOf`), as HermiT does, answers questions about individuals much faster. See
[the specification](algorithms.md), Sections 8 and 9.
