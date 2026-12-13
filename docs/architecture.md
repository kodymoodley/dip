# How the code is laid out

This page is for people who change DIP. It says where each part of the work happens and why the
code is split the way it is. What the reasoner computes is in the
[specification](algorithms.md); this page refers to its sections.

## Modules

| Module | Depends on | Published | Role |
|---|---|---|---|
| `dip-core` | OWLAPI, HermiT | Maven Central | the library |
| `dip-cli` | `dip-core`, picocli | GitHub Releases, as `dip.jar` | the command-line tool |
| `dip-reference` | OWLAPI, HermiT | no | a slow reasoner that follows the definitions step by step |
| `dip-benchmarks` | `dip-core`, JMH | no | speed measurements |

`dip-core` uses `dip-reference` only in its tests, to check its answers. The reference reasoner
shares no code with the library, so that a mistake in one shows up as a difference between
them.

## The library

The library is one package, `io.github.kodymoodley.dip`. Its public classes are the API. The
classes that do the work are package-private, so they can change in any release.

### The API

- `KnowledgeBase` reads an OWL ontology into strict axioms, defaults and assertions (Section 2).
  `KnowledgeBase.warnings` lists parts of the ontology that DIP reads in a way the author may
  not expect.
- `DefeasibleReasoner` answers every question. It ranks the knowledge base when it is built,
  and holds one classical reasoner until it is closed.
- `Ranking`, `Default`, `Rank` and `Closure` are the values that go in and out.
- `SavedRanking` writes a ranking to an ontology and reads it back.
- The exceptions say what went wrong in terms the caller can act on.

### Answering a question

1. **Ranking** (Section 4). `RankedKnowledgeBase` computes the ranking, and keeps a classical
   checker loaded with the strict axioms T*. Every later check goes through it.
2. **Classical checks** (⊨ in the specification). `EntailmentChecker` asks the classical reasoner
   whether a set of axioms entails a class subsumption, loading the axioms only when the set
   changes. `CheckedReasonerFactory` makes sure the reasoner works before DIP uses it
   (Section 9), and sets up HermiT so that an interrupt is not lost.
3. **Questions about classes** (Section 6). `DefaultSelection` picks the defaults that rational,
   relevant and lexicographic closure apply to the question's subject. `Justifications` finds
   the conflicts that relevant closure needs. `PreferentialClosure` is separate, because it does
   not use the ranking of the knowledge base: it ranks a changed copy (Section 6.3).
4. **Questions about individuals** (Section 7). `IndividualAnswers` splits the assertions into
   `Clusters` of linked individuals, builds the `Extensions` of each cluster, and checks the
   question against every extension.

### Shared parts

- `AnswerCache` remembers the answers to classical checks. A cache is limited in size, so a
  long-running program does not run out of memory.
- `Ordered` keeps sets in a fixed order, so that every run gives the classical reasoner the same
  input and the same answers.
- `Fingerprint` identifies the knowledge base a saved ranking was computed for.
- `Speedups` switches off the speed-ups (clusters and the single-extension check), so that the
  tests can check that they never change an answer.

### Threads and interrupts

A `DefeasibleReasoner` must be used by one thread at a time, because OWL reasoners in general
are not thread-safe. To stop a question, interrupt the thread that asks it; the question then
throws `ReasoningInterruptedException`. Every class that calls the classical reasoner checks for
an interrupt before each call, because HermiT may clear it.

## The command-line tool

`Main` sets up picocli and turns exceptions into one-line messages and exit statuses. Each
command (`RankCommand`, `EntailsCommand`, `InstanceCommand`) reads its options into a
`KnowledgeBase`, asks the library, and prints a `Table`. `ManchesterSyntax` reads questions in
the form Protégé writes axioms. `RunOptions` holds `--timeout` and `--debug`, and `TimeLimit`
interrupts a command that runs too long. Standard output carries only answers; messages go to
standard error.

## Tests

- **Unit tests** in each module test one class each.
- **Test cases** in `test-cases/` hold small ontologies with the answers the papers give or that
  were worked out by hand. Both the library and the reference reasoner must give every answer.
- **Comparison tests** (`ReferenceComparisonTest`) ask the library and the reference reasoner
  the same questions about random knowledge bases.
- **Semantic tests** (`PropositionalSemanticsTest`) check the closures against their
  definitions in terms of ranked models, on random propositional knowledge bases.
- **Property tests** (`KlmPropertiesTest`, `MetamorphicTest`) check the properties the closures
  must have, and that renaming, reordering or switching off the speed-ups changes no answer.
- **Mutation testing** runs each night (`.github/workflows/nightly.yml`): PIT changes the library
  in small ways, and `reference/mutants.py` plants known mistakes in the reference reasoner.
  Each change must make some test fail.
