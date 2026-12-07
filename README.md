# DIP: defeasible reasoning for OWL ontologies

DIP computes what follows from an OWL ontology in which some subclass axioms are marked
defeasible, meaning they hold "usually" rather than always. It implements the KLM-style
closures for description logics from the literature: preferential, rational, basic relevant,
minimal relevant and lexicographic closure, for classes and (except preferential closure)
for individuals.

This is a rewrite of the [Defeasible Inference Platform](https://github.com/kodymoodley/defeasibleinferenceplatform)
Protégé plugin as a standalone Java library and command-line tool. A new Protégé plugin will
be built on top of the library later.

## Status

Work in progress. Nothing is released yet.

Done so far:

- [docs/algorithms.md](docs/algorithms.md): the specification. It says what the reasoner must
  compute and which paper definition each part follows.
- [docs/proofs.md](docs/proofs.md): proofs of results the specification uses that are not in the papers.
- [docs/audit.md](docs/audit.md): where the legacy plugin differs from the specification, and why.
- [test-cases/](test-cases): small ontologies with the answers a correct reasoner must give.
- [reference/](reference): a slow reasoner that follows the definitions step by step and
  checks every answer in `test-cases/`.

In progress: the library (`dip-core`). It reads a knowledge base from an ontology, ranks its
defaults, and answers whether a default `C ⊑~ D` follows in preferential, rational, basic
relevant, minimal relevant or lexicographic closure. The entry point is `DefeasibleReasoner`.
Questions about individuals come next.

## Layout

| Folder | Maven module | What it holds |
|---|---|---|
| `dip-core/` | `dip-core` | the library |
| `dip-cli/` | `dip-cli` | the command-line tool |
| `reference/` | `dip-reference` | the reference reasoner; used only for testing, never published |
| `test-cases/` | | ontologies and expected answers |
| `docs/` | | specification, proofs, audit of the legacy plugin |

## Marking an axiom as defeasible

Annotate the axiom with `http://cair.org.za/defeasible` and the value `true` (`1`, `True`
and `TRUE` work too):

```
SubClassOf(Annotation(<http://cair.org.za/defeasible> "true"^^xsd:boolean) :Bird :Flies)
```

`DisjointClasses` and `EquivalentClasses` can be marked the same way (see
[docs/algorithms.md](docs/algorithms.md), Section 2).

## Using the library

```java
OWLOntologyManager manager = OWLManager.createOWLOntologyManager();
OWLOntology ontology = manager.loadOntologyFromOntologyDocument(new File("birds.owl"));
OWLDataFactory df = manager.getOWLDataFactory();
OWLClass penguin = df.getOWLClass("http://example.org/birds#Penguin");
OWLClass flies = df.getOWLClass("http://example.org/birds#Flies");

try (DefeasibleReasoner reasoner = DefeasibleReasoner.of(KnowledgeBase.from(ontology))) {
  if (reasoner.isConsistent()) {
    // Do typical penguins fly, in rational closure?
    boolean penguinsFly = reasoner.entailsDefault(Closure.RATIONAL, penguin, flies);
  }
}
```

`DefeasibleReasoner.of(knowledgeBase, reasonerFactory)` uses another OWL reasoner instead of
HermiT.

## Choosing a classical reasoner

DIP reduces every defeasible question to classical entailment checks, so it can work with any
OWL reasoner (any OWLAPI `OWLReasonerFactory`) that is sound and complete for the checks it
asks. HermiT is the default and is recommended for OWL 2 DL.

The checks use negation and disjunction even when your ontology does not, so the reasoner must
be complete for at least ALC plus whatever your ontology uses. An EL-only reasoner such as ELK
is not enough. DIP asks each reasoner a few basic questions before using it and refuses one that
answers wrongly, but passing them does not prove completeness. See
[docs/algorithms.md](docs/algorithms.md), Section 9.

## Building

You need JDK 25 on `JAVA_HOME`. The Maven wrapper downloads the right Maven version.

```sh
./mvnw verify                                 # build everything and run all tests, including every test case
bash reference/run.sh                         # only the test cases, with a line per case
bash reference/run.sh issue-1-special-penguin # one case
```

`./mvnw verify` also checks:

- that the code compiles without warnings (`-Xlint:all -Werror`);
- nullness, with NullAway: in packages marked `@NullMarked`, nothing may be null unless it is marked `@Nullable`;
- the doc comments of `dip-core`, which must build without warnings;
- the formatting, with google-java-format. Run `./mvnw spotless:apply` to fix it.

## Licence

[Apache License 2.0](LICENSE). The legacy plugin was released under the LGPL; this rewrite
shares no code with it.
