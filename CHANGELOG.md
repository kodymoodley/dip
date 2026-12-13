# Changes

Each release lists what changed. **Changes to answers** comes first, because a different answer
to the same question matters more to users than any other change. The version numbers follow
[Semantic Versioning](https://semver.org/); before 1.0, a minor version (0.x) may change the API.

## 0.1.0 (not released yet)

The first release of the rewrite: the library `dip-core` on Maven Central and the command-line
tool `dip.jar` on GitHub.

### Changes to answers

Compared with the legacy Protégé plugin, DIP now gives the answers that the papers define.
[docs/audit.md](docs/audit.md) lists each difference with a test case. The main ones:

- The ranking is computed again after totally exceptional defaults are moved into the strict
  axioms, so some defaults get a different rank (audit L1).
- A knowledge base with roles can be consistent even when its classical translation is not
  (L2).
- Defaults are applied only to the element being described, not to every element (L3).
- Lexicographic closure looks at every rank, not only the first rank that conflicts (L4).
- Relevant closure finds its justifications for the question's concept, not for the whole
  ontology (L5).
- Questions about individuals use the defaults of rank 0, and find every extension (L6, L7,
  L16).
- Preferential closure answers questions about classes (L18).
- A defeasible axiom is one whose `http://cair.org.za/defeasible` annotation has the value
  `true`; a comment that mentions the word no longer counts (L13).

### Added

- The library: ranking, consistency, the five closures for classes, four of them for
  individuals, saving and loading rankings, and `entails` for a whole OWL axiom.
- The command-line tool, with the commands `rank`, `entails` and `instance`, and the options
  `--offline`, `--timeout` and `--debug`.
- A specification, proofs of the results it uses that are not in the papers, a guide, and the
  test cases in `test-cases/`.
