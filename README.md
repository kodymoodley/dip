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

Next: the library (`dip-core`) and the command-line tool (`dip-cli`).

## Marking an axiom as defeasible

Annotate the axiom with `http://cair.org.za/defeasible` and the value `true`:

```
SubClassOf(Annotation(<http://cair.org.za/defeasible> "true"^^xsd:boolean) :Bird :Flies)
```

`DisjointClasses` and `EquivalentClasses` can be marked the same way (see
[docs/algorithms.md](docs/algorithms.md), Section 2).

## Checking the test cases

You need JDK 25 on `JAVA_HOME` and Maven.

```sh
bash reference/run.sh
```

## Licence

[Apache License 2.0](LICENSE). The legacy plugin was released under the LGPL; this rewrite
shares no code with it.
