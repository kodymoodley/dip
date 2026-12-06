# Test cases

Each case is a small ontology plus the answers a correct reasoner must give for it. The answers come from the papers listed in [../docs/algorithms.md](../docs/algorithms.md), not from any implementation.

- `<id>.ofn` is the ontology in OWL functional syntax. A defeasible axiom carries the annotation `<http://cair.org.za/defeasible> "true"^^xsd:boolean`. The legacy code finds defaults by the word "defeasible" in the annotation, so it reads these files too.
- `<id>.json` holds the expected answers.

## Expected-answer format

```json
{
  "id": "relevant-blood-cells",
  "title": "...",
  "source": "paper and example number, or hand-written",
  "consistent": true,
  "ranking": { "ranks": [["VRBC SubClassOf hasCM some Thing", "..."], ["..."]], "infinite": [] },
  "conceptRanks": { "MRBC": 1, "C": "infinite" },
  "entailments": [
    { "query": "MRBC |~ hasCM some Thing",
      "expected": { "preferential": false, "rational": false, "basicRelevant": true,
                    "minimalRelevant": true, "lexicographic": true },
      "basis": "paper", "note": "..." }
  ],
  "abox": {
    "extensions": { "rational": 1, "basicRelevant": 2, "minimalRelevant": 2, "lexicographic": 2 },
    "instances": [
      { "individual": "b", "class": "Swims",
        "inEvery": { "rational": true, "basicRelevant": false, "minimalRelevant": false, "lexicographic": false },
        "inSome":  { "rational": true, "basicRelevant": true, "minimalRelevant": true, "lexicographic": true } }
    ]
  }
}
```

- Class expressions are in Manchester syntax with the short names of the case's ontology. `C |~ D` is a defeasible query and `C SubClassOf D` a classical one.
- Every query gives an answer for all five closures. Read in the order preferential, rational, basic relevant, minimal relevant, lexicographic, the answers must never go from `true` to `false`, because each closure contains the one before it. The runner checks both rules.
- `ranks` lists the defaults of rank 0, 1, ... as subsumptions. `infinite` lists the defaults of infinite rank.
- A concept rank is a number from 0 to n + 1, or `"infinite"` for an unsatisfiable concept.
- `extensions` counts the distinct ABox extensions of each closure (docs/algorithms.md, Section 7). `inEvery` means entailed in every extension, `inSome` in at least one. Each names rational, basic relevant, minimal relevant and lexicographic closure; preferential closure has no ABox procedure. The strength order does **not** hold for individuals (case `abox-strength-order-fails`), so the runner does not check it there.
- For every defeasible query `C |~ D` with a satisfiable C, the runner also asks the question about a new individual x with only the assertion C(x), in each of the four ABox closures, and checks that the answer is the expected answer of the query.
- `basis` is `paper` when the paper states the answer, otherwise it says how the answer was derived.
- Optional fields: `note`, and `pendingDecision` for answers that depend on an open decision.

## What the cases cover

Each query has one of six answer patterns over the five closures, written weakest first (preferential, rational, basic relevant, minimal relevant, lexicographic). The cases contain every pattern, each for several different reasons:

| Pattern | Meaning | Queries | Reasons covered |
|---|---|---|---|
| `11111` | every closure | 77 + 5 classical | own defaults; KLM rules that need no RM (And, Or, CM, Cut, "a typical bird is not a penguin"); unsatisfiable antecedents |
| `01111` | needs RM or the ranking | 19 | a subclass inherits typical properties; adding an unrelated class; contraposition; reasoning by cases with an exceptional case (`preferential-vs-rational`, `preferential-tocl-example-2`) |
| `00111` | relevant closure keeps defaults that play no part in the conflict | 25 | drowning; the Nixon diamond (`abox-nixon`); irrelevant defaults on every rank; relevant defaults above k (`relevant-three-ranks`) |
| `00011` | minimal relevant closure keeps the higher-ranked part of a justification | 3 | k raised by a second justification (`relevant-basic-vs-minimal`, `relevant-sickle-cells`, `relevant-three-ranks`) |
| `00001` | only lexicographic closure | 10 | counting defaults inside a rank (`lc-cardinality`); a tie at the highest rank decided by lower ranks (`lc-tie-lower-rank`); disjunctions over several bases (`lc-two-bases`); the CM, RM and Or failures of relevant closure (`relevant-fails-cm-rm`, `relevant-fails-or`) |
| `00000` | no closure | 34 + 3 classical | false-positive guards: `C |~ Nothing` for exceptional but satisfiable C; conclusions of defeated defaults; defaults applied to role successors; invented disjointness |

For individuals, the 47 expected "in every extension" answers have these patterns over rational, basic relevant, minimal relevant and lexicographic closure: `1111` 19, `0111` 6, `0011` 1 (`abox-penguins-hunting`), `0000` 20, and `1000` 1 (`abox-strength-order-fails`, where the stronger closures lose a conclusion of rational closure). The patterns `0001` and `0011` are also covered through the check above, for individuals with no role assertions.

[../reference/mutants.py](../reference/mutants.py) plants 33 typical mistakes in a copy of the reference reasoner, one at a time, and runs every case against each. Every mistake is caught by at least one check. Run it after changing the cases, and add a case for any mistake that survives:

```sh
bash reference/run.sh   # once, to build target/cp.txt
python -I reference/mutants.py . <empty-work-dir>
```

## Running

You need JDK 25 on `JAVA_HOME` and Maven.

```sh
./mvnw verify                    # part of the normal build: every answer against the reference reasoner
bash reference/run.sh            # the same, with a line per case
bash reference/run.sh rc-students # one case
# in a clone of the legacy repository (defeasibleinferenceplatform):
bash oracle/run.sh <path-to-dip>/test-cases   # compare the legacy code with these answers
```

The reference reasoner in [../reference](../reference) follows the paper definitions step by step and is slow on purpose. All answers in this folder pass against it.

## Adding a case

1. Write the ontology. Keep it small: the reference reasoner tries subsets and individual orders exhaustively, so up to about 12 defaults and 4 individuals.
2. Work out the answers from the definitions and write the JSON. Say where each answer comes from.
3. Run `bash reference/run.sh <id>`. If it disagrees, find out which side is wrong before changing anything.
