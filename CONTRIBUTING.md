# Contributing to DIP

Thank you for helping. Questions, bug reports and pull requests are all welcome on GitHub.

## Reporting a wrong answer

A wrong answer is the most useful report, and the easiest to act on when it comes as a test
case:

1. Make the ontology as small as you can while it still gives the wrong answer. Save it in
   functional syntax (`.ofn`); Protégé can save in this format.
2. Run the question with the command-line tool and copy the output, for example
   `java -jar dip.jar entails small.ofn "Penguin SubClassOf Flies"`.
3. Say which answer you expected for which closure, and why: a paper, a proof, or a model that
   shows the answer.

Open an issue with these three things. If you can, add the case to `test-cases/` yourself: an
`.ofn` file and a `.json` file with the expected answers, as described in
[test-cases/README.md](test-cases/README.md). `bash reference/run.sh your-case-id` then checks
the expected answers against the reference reasoner, and `./mvnw verify` checks them against the
library.

A security problem should be reported privately instead; see [SECURITY.md](SECURITY.md).

## Building and testing

You need JDK 25. The Maven wrapper downloads the right Maven version.

```sh
./mvnw verify                              # build and run every test
./mvnw spotless:apply                      # format the Java code
./mvnw -pl dip-core -am -P mutation verify -Djacoco.skip=true  # mutation testing, about half an hour
```

`./mvnw verify` fails on any compiler warning, on code that is not formatted, on a doc comment
in `dip-core` that does not build, and when the tests cover less of `dip-core` than the limits in
`dip-core/pom.xml`.

The random tests in `dip-core` use the same seeds on every run. A failure names its seed. To try
other seeds, set the first one: `./mvnw -pl dip-core -am verify -Ddip.firstSeed=5000`.

## Pull requests

- Keep each pull request to one change, with tests. A change to an answer needs a test case in
  `test-cases/` and an entry under **Changes to answers** in [CHANGELOG.md](CHANGELOG.md).
- A change to what the reasoner computes starts in the specification,
  [docs/algorithms.md](docs/algorithms.md), with the paper it follows or a proof in
  [docs/proofs.md](docs/proofs.md).
- [docs/architecture.md](docs/architecture.md) explains how the code is laid out.
- Write documentation and comments in plain English, and explain why the code does what it
  does.
- The build workflow must pass on Linux and Windows.

By contributing, you agree that your contribution is licensed under the
[Apache License 2.0](LICENSE).
