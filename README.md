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

Work in progress. Nothing is released yet. The library (`dip-core`) and the command-line tool
(`dip-cli`) are complete and tested; the first release is being prepared.

## Quick start

Build the command-line tool with `./mvnw package`, then ask a question about an ontology:

```
$ java -jar dip-cli/target/dip.jar entails birds.owl "Penguin SubClassOf HasWings"
Penguin SubClassOf HasWings
  strict            no
  preferential      no
  rational          no
  basic relevant    yes
  minimal relevant  yes
  lexicographic     yes
```

From Java, start with `DefeasibleReasoner`:

```java
try (DefeasibleReasoner reasoner = DefeasibleReasoner.of(KnowledgeBase.from(ontology))) {
  boolean penguinsFly = reasoner.entailsDefault(Closure.RATIONAL, penguin, flies);
}
```

## Documentation

- [Guide](docs/guide.md): marking axioms as defeasible, the library, the command-line tool and
  the choice of classical reasoner.
- [Specification](docs/algorithms.md): what the reasoner must compute and which paper
  definition each part follows.
- [Proofs](docs/proofs.md) of results the specification uses that are not in the papers.
- [Ranking file format](docs/ranking-format.md): the file a saved ranking is written to.
- [API documentation](https://kodymoodley.github.io/dip/api/) of the library, made from its
  doc comments.
- [Audit of the legacy plugin](https://github.com/kodymoodley/dip/blob/main/docs/audit.md):
  where the legacy plugin differs from the specification, and why.

## Layout

| Folder | Maven module | What it holds |
|---|---|---|
| `dip-core/` | `dip-core` | the library |
| `dip-cli/` | `dip-cli` | the command-line tool |
| `reference/` | `dip-reference` | a slow reasoner that follows the definitions step by step; used only for testing, never published |
| `dip-benchmarks/` | `dip-benchmarks` | speed measurements; never published |
| `test-cases/` | | small ontologies with the answers a correct reasoner must give |
| `docs/` | | guide, specification, proofs, audit of the legacy plugin |

The library is one Java package. Its public classes are the API, and the classes that do the
work are package-private, so they can change without breaking anyone's code. Splitting them
into several packages would force them to be public. A Java module (`module-info.java`) could
hide them instead, but OWLAPI and HermiT are not modules yet.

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

DIP is under the [Apache License 2.0](https://github.com/kodymoodley/dip/blob/main/LICENSE).
The legacy plugin was released under the LGPL; this rewrite shares no code with it.

The library uses OWLAPI and HermiT; HermiT is under the GNU LGPL 3.0. The command-line jar
`dip.jar` bundles these and other libraries under their own licences. It lists them in
`THIRD-PARTY.txt` and holds their licence texts in `META-INF/licenses/`, which starts with a
`README.txt`.
