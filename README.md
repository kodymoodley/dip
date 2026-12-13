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

Version 0.1.0 is the first release. The library and the command-line tool are complete and
tested; the API may still change before version 1.0.

## Installing

DIP needs Java 25 or later.

- **Command-line tool:** download `dip.jar` from the
  [releases page](https://github.com/kodymoodley/dip/releases). It holds everything it needs.
- **Library:** add `dip-core` from Maven Central. It brings OWLAPI 5.5.1 and HermiT with it.

  ```xml
  <dependency>
    <groupId>io.github.kodymoodley.dip</groupId>
    <artifactId>dip-core</artifactId>
    <version>0.1.0</version>
  </dependency>
  ```

## Quick start

Ask a question about an ontology:

```
$ java -jar dip.jar entails test-cases/drowning-penguins.ofn "Penguin SubClassOf HasWings"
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
  if (reasoner.isConsistent()) {
    boolean penguinsFly = reasoner.entailsDefault(Closure.RATIONAL, penguin, flies);
  }
}
```

## Documentation

- [Guide](docs/guide.md): marking axioms as defeasible, the library, the command-line tool and
  the choice of classical reasoner.
- [Specification](docs/algorithms.md): what the reasoner must compute and which paper
  definition each part follows.
- [Proofs](docs/proofs.md) of results the specification uses that are not in the papers.
- [Ranking file format](docs/ranking-format.md): the file a saved ranking is written to.
- [Architecture](docs/architecture.md): how the code is laid out, for people who change it.
- [API documentation](https://kodymoodley.github.io/dip/api/) of the library, made from its
  doc comments.
- [Releasing](https://github.com/kodymoodley/dip/blob/main/docs/releasing.md): how a release is
  published.
- [Audit of the legacy plugin](https://github.com/kodymoodley/dip/blob/main/docs/audit.md):
  where the legacy plugin differs from the specification, and why.
- [Changes](https://github.com/kodymoodley/dip/blob/main/CHANGELOG.md) in each release, with
  changes to answers first.
- [Contributing](https://github.com/kodymoodley/dip/blob/main/CONTRIBUTING.md), including how
  to report a wrong answer, and [security](https://github.com/kodymoodley/dip/blob/main/SECURITY.md).

## Limitations

- **Defaults apply only to the element being described**, not to the elements it is linked to by
  roles. This is how the closures in the papers work (specification, Section 6.7, and the test
  case `boss-worker`).
- **Preferential closure answers questions about classes only.** No paper defines it for
  individuals.
- **Questions about individuals** in basic relevant, minimal relevant and lexicographic closure
  follow a construction that the specification adapts from rational closure, because the papers
  leave these as future work (specification, Section 7). An individual named only in the
  question gets no defaults.
- **The work grows quickly with the number of linked individuals.** Individuals linked by role
  assertions are reasoned about together, and the number of orders to try grows with the
  factorial of the size of a linked group.
- **The results are proved for the description logic ALC**, and the papers state that they carry
  over up to SHIQ. DIP warns about constructs beyond SHIQ, such as nominals.
- **The classical reasoner must be complete for at least ALC**, even for an ontology in a smaller
  language such as EL, because DIP's checks use negation and disjunction.

## Citing

If you use DIP in research, please cite it: GitHub's "Cite this repository" button gives the
reference from [CITATION.cff](https://github.com/kodymoodley/dip/blob/main/CITATION.cff).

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
- the formatting, with google-java-format. Run `./mvnw spotless:apply` to fix it;
- that the tests cover enough of `dip-core`, with JaCoCo. The report is in
  `dip-core/target/site/jacoco/index.html`.

Slower checks run each night: mutation testing, and the random tests on new seeds
([CONTRIBUTING.md](https://github.com/kodymoodley/dip/blob/main/CONTRIBUTING.md) says how to run
them yourself).

## Licence

DIP is under the [Apache License 2.0](https://github.com/kodymoodley/dip/blob/main/LICENSE).
The legacy plugin was released under the LGPL; this rewrite shares no code with it.

The library uses OWLAPI and HermiT; HermiT is under the GNU LGPL 3.0. The command-line jar
`dip.jar` bundles these and other libraries under their own licences. It lists them in
`THIRD-PARTY.txt` and holds their licence texts in `META-INF/licenses/`, which starts with a
`README.txt`.
