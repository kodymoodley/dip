"""Checks that the test cases catch typical mistakes.

Each mutant plants one mistake in a copy of the reference reasoner, compiles it, and runs every
test case against it. A mutant is "killed" when at least one check fails. A mutant that survives
shows a gap in the test cases.

Run reference/run.sh once first (it writes target/cp.txt). Needs JDK 25 and Python 3.
Usage: python -I reference/mutants.py <repo-root> <empty-work-dir> [mutant name ...]"""
import os, re, shutil, subprocess, sys

REPO, WORK = sys.argv[1], sys.argv[2]
ONLY = set(sys.argv[3:])
SRC = os.path.join(REPO, "reference", "src", "main", "java")
PKG = os.path.join("io", "github", "kodymoodley", "dip", "reference")
CP = open(os.path.join(REPO, "reference", "target", "cp.txt")).read().strip()
SEP = ";" if os.name == "nt" else ":"

GLOBAL_EXCLUDES = """
  private boolean globallyExcludes(Set<OWLAxiom> strict, List<Default> defaults, OWLClassExpression concept) {
    Set<OWLAxiom> axioms = new LinkedHashSet<>(strict);
    defaults.forEach(d -> axioms.add(df.getOWLSubClassOfAxiom(df.getOWLThing(), d.materialisation(df))));
    return classical.unsatisfiable(axioms, concept);
  }

  private OWLClassExpression conjunction("""

LC_LOOP = """      for (List<Default> chosen : partial) {
        for (List<Default> subset : subsetsLargestFirst(ranking.ranks().get(k))) {
          if (subset.size() < bestSize) {
            break;
          }
          List<Default> candidate = concat(chosen, subset);
          if (fits.test(candidate)) {
            if (subset.size() > bestSize) {
              bestSize = subset.size();
              best.clear();
            }
            best.add(candidate);
          }
        }
      }"""

FOLLOWS = """    return classical.entails(
        ranking.strict(),
        df.getOWLSubClassOfAxiom(df.getOWLObjectIntersectionOf(conjunction(defaults), sub), sup));"""

RC_CHOICE = "      case RATIONAL -> List.of(ranking.fromRank(firstFittingRank(fits)));"

PREF_FIRST = "    List<Default> defaults = concat(kb.defaults(), List.of(new Default(sub, df.getOWLObjectComplementOf(sup))));"

MUTANTS = {
    # --- ranking ---
    "ranking: no repeat loop (legacy L1)": [(
        "      remaining.removeAll(fixedPoint);\n",
        """      remaining.removeAll(fixedPoint);
      List<List<Default>> once = new ArrayList<>();
      for (int j = 0; j < sequence.size() - 1; j++) {
        List<Default> r = new ArrayList<>(sequence.get(j));
        r.removeAll(sequence.get(j + 1));
        once.add(r);
      }
      return new Ranking(strict, once, infinite);
""")],
    "ranking: global exceptionality check (Casini-Straccia)": [
        ("filter(d -> excludes(strict, current, d.antecedent()))", "filter(d -> globallyExcludes(strict, current, d.antecedent()))"),
        ("\n  private OWLClassExpression conjunction(", GLOBAL_EXCLUDES)],
    "concept rank: infinite instead of n+1": [(
        "    return new ConceptRank.Finite(firstFittingRank(fitsConcept(concept)));",
        "    int i = firstFittingRank(fitsConcept(concept));\n"
        "    return i > ranking.top() ? new ConceptRank.Infinite() : new ConceptRank.Finite(i);")],
    "consistency: classical translation (legacy L2)": [(
        "return classical.consistent(ranking.strict()) && classical.consistent(union(ranking.strict(), kb.abox()));",
        "return classical.consistent(union(union(kb.strict(), kb.abox()), "
        "kb.defaults().stream().<OWLAxiom>map(d -> d.asSubClassOf(df)).collect(java.util.stream.Collectors.toSet())));")],
    # --- shared by the closures ---
    "closures: defaults applied to every element (legacy L3)": [(FOLLOWS, """    Set<OWLAxiom> axioms = new LinkedHashSet<>(ranking.strict());
    defaults.forEach(d -> axioms.add(df.getOWLSubClassOfAxiom(df.getOWLThing(), d.materialisation(df))));
    return classical.entails(axioms, df.getOWLSubClassOfAxiom(sub, sup));""")],
    "closures: defaults treated as strict axioms": [(FOLLOWS, """    Set<OWLAxiom> axioms = new LinkedHashSet<>(ranking.strict());
    kb.defaults().forEach(d -> axioms.add(d.asSubClassOf(df)));
    return classical.entails(axioms, df.getOWLSubClassOfAxiom(sub, sup));""")],
    "closures: forget strict knowledge found by ranking": [(FOLLOWS, FOLLOWS.replace("ranking.strict(),", "kb.strict(),"))],
    # --- preferential ---
    "preferential: same as rational": [(PREF_FIRST, "    if (true) return rational(sub, sup);\n" + PREF_FIRST)],
    "preferential: classical entailment only": [(PREF_FIRST, "    if (true) return classical(sub, sup);\n" + PREF_FIRST)],
    "preferential: ranking of extended KB without repeat loop": [(PREF_FIRST, PREF_FIRST + """
    Default added = new Default(sub, df.getOWLObjectComplementOf(sup));
    if (true) return classical.unsatisfiable(kb.strict(), sub)
        || exceptionalitySequence(new LinkedHashSet<>(kb.strict()), defaults).getLast().contains(added);""")],
    # --- rational ---
    "rational: uses rank i+1": [(
        "case ConceptRank.Finite(int i) -> follows(ranking.fromRank(i), sub, sup);",
        "case ConceptRank.Finite(int i) -> follows(ranking.fromRank(i + 1), sub, sup);")],
    "rational: uses only rank i, not ranks >= i": [(
        "case ConceptRank.Finite(int i) -> follows(ranking.fromRank(i), sub, sup);",
        "case ConceptRank.Finite(int i) -> follows(i > ranking.top() ? List.of() : ranking.ranks().get(i), sub, sup);")],
    # --- lexicographic ---
    "lexicographic: lowest rank compared first": [(
        "for (int k = ranking.top(); k >= 0; k--) {", "for (int k = 0; k <= ranking.top(); k++) {")],
    "lexicographic: maximal by inclusion, not by count": [(LC_LOOP, """      for (List<Default> chosen : partial) {
        List<List<Default>> maximal = new ArrayList<>();
        for (List<Default> subset : subsetsLargestFirst(ranking.ranks().get(k))) {
          if (fits.test(concat(chosen, subset))
              && maximal.stream().noneMatch(f -> f.containsAll(subset))) {
            maximal.add(subset);
          }
        }
        maximal.forEach(f -> best.add(concat(chosen, f)));
      }""")],
    "lexicographic: lower ranks maximised per branch": [(LC_LOOP, """      for (List<Default> chosen : partial) {
        int branchBest = -1;
        for (List<Default> subset : subsetsLargestFirst(ranking.ranks().get(k))) {
          if (subset.size() < branchBest) {
            break;
          }
          List<Default> candidate = concat(chosen, subset);
          if (fits.test(candidate)) {
            branchBest = subset.size();
            best.add(candidate);
          }
        }
      }""")],
    "lexicographic: resolves only one rank (legacy L4)": [(
        "    return lexicographicBases(fitsConcept(sub)).stream().allMatch(basis -> follows(basis, sub, sup));",
        """    int r = switch (conceptRank(sub)) { case ConceptRank.Finite(int v) -> v; case ConceptRank.Infinite() -> 0; };
    if (r == 0) {
      return follows(ranking.fromRank(0), sub, sup);
    }
    List<List<Default>> bases = new ArrayList<>();
    int most = -1;
    for (List<Default> subset : subsetsLargestFirst(ranking.ranks().get(r - 1))) {
      if (subset.size() < most) {
        break;
      }
      List<Default> candidate = concat(ranking.fromRank(r), subset);
      if (!excludes(ranking.strict(), candidate, sub)) {
        most = subset.size();
        bases.add(candidate);
      }
    }
    return bases.stream().allMatch(b -> follows(b, sub, sup));""")],
    # --- relevant ---
    "basic relevant: removes all relevant defaults": [(
        "i <= ranking.top() && !kept.isEmpty() && someNotHit(sets, removed); i++) {",
        "i <= ranking.top() && !kept.isEmpty() && (!minimal || someNotHit(sets, removed)); i++) {")],
    "minimal relevant: same as basic": [(
        "sets.add(minimal ? lowestRanked(justification) : justification);", "sets.add(justification);")],
    "basic relevant: same as minimal": [(
        "sets.add(minimal ? lowestRanked(justification) : justification);", "sets.add(lowestRanked(justification));")],
    "relevant: global justifications (legacy L5)": [
        ("return follows(relevantKept(fitsConcept(sub), minimal), sub, sup);",
         "return follows(relevantKept(d -> !globallyExcludes(ranking.strict(), d, sub), minimal), sub, sup);"),
        ("\n  private OWLClassExpression conjunction(", GLOBAL_EXCLUDES)],
    "relevant: justifications not minimal": [(
        "boolean containsKnown = found.stream().anyMatch(candidate::containsAll);", "boolean containsKnown = false;")],
    "basic relevant: stops at the lowest justification rank": [(
        "i <= ranking.top() && !kept.isEmpty() && someNotHit(sets, removed); i++) {",
        "i <= ranking.top() && !kept.isEmpty() && sets.stream().allMatch(s -> s.stream().noneMatch(removed::contains)); i++) {")],
    "lexicographic: bases checked with the global form": [
        ("lexicographicBases(fitsConcept(sub))", "lexicographicBases(d -> !globallyExcludes(ranking.strict(), d, sub))"),
        ("\n  private OWLClassExpression conjunction(", GLOBAL_EXCLUDES)],
    "concept rank: global form": [
        ("firstFittingRank(fitsConcept(concept))", "firstFittingRank(d -> !globallyExcludes(ranking.strict(), d, concept))"),
        ("\n  private OWLClassExpression conjunction(", GLOBAL_EXCLUDES)],
    # --- ABox ---
    "abox: defaults start at rank 1 (legacy L6)": [(RC_CHOICE,
        "      case RATIONAL -> List.of(ranking.fromRank(Math.max(1, firstFittingRank(fits))));")],
    "abox: only one order of the individuals": [(
        "for (List<OWLNamedIndividual> order : permutations(individuals)) {",
        "for (List<OWLNamedIndividual> order : List.of(individuals)) {")],
    "abox: weakest default first": [(RC_CHOICE,
        "      case RATIONAL -> List.of(fits.test(ranking.fromRank(Math.max(0, ranking.top())))"
        " ? ranking.fromRank(Math.max(0, ranking.top())) : List.of());")],
    "abox: fits test ignores the defaults already given": [(
        "union(union(ranking.strict(), assertions), typical(defaults, individual))",
        "union(union(ranking.strict(), kb.abox()), typical(defaults, individual))")],
    "abox lexicographic: only the first basis": [(
        "      case LEXICOGRAPHIC -> lexicographicBases(fits);",
        "      case LEXICOGRAPHIC -> List.of(lexicographicBases(fits).getFirst());")],
    "abox lexicographic: same as rational": [(
        "      case LEXICOGRAPHIC -> lexicographicBases(fits);",
        "      case LEXICOGRAPHIC -> List.of(ranking.fromRank(firstFittingRank(fits)));")],
    "abox basic relevant: same as rational": [(
        "      case BASIC_RELEVANT -> List.of(relevantKept(fits, false));",
        "      case BASIC_RELEVANT -> List.of(ranking.fromRank(firstFittingRank(fits)));")],
    "abox minimal relevant: same as basic": [(
        "      case MINIMAL_RELEVANT -> List.of(relevantKept(fits, true));",
        "      case MINIMAL_RELEVANT -> List.of(relevantKept(fits, false));")],
    "abox: rational closure gives no default when the strongest does not fit": [(RC_CHOICE,
        "      case RATIONAL -> List.of(fits.test(ranking.fromRank(0)) ? ranking.fromRank(0) : List.of());")],
}


def run(name, edits):
    tag = re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")
    root = os.path.join(WORK, tag)
    shutil.rmtree(root, ignore_errors=True)
    shutil.copytree(SRC, os.path.join(root, "src"))
    target = os.path.join(root, "src", PKG, "ReferenceReasoner.java")
    text = open(target, encoding="utf-8").read()
    for old, new in edits:
        assert text.count(old) == 1, f"{name}: pattern found {text.count(old)} times: {old[:60]}"
        text = text.replace(old, new)
    open(target, "w", encoding="utf-8").write(text)
    sources = [os.path.join(dp, f) for dp, _, fs in os.walk(os.path.join(root, "src")) for f in fs if f.endswith(".java")]
    out = os.path.join(root, "classes")
    c = subprocess.run(["javac", "-nowarn", "-d", out, "-cp", CP] + sources, capture_output=True, text=True)
    if c.returncode != 0:
        return name, "COMPILE ERROR", c.stderr[-800:]
    r = subprocess.run(["java", "-cp", out + SEP + CP, "io.github.kodymoodley.dip.reference.CaseRunner",
                        os.path.join(REPO, "test-cases")], capture_output=True, text=True)
    fails = [l for l in r.stdout.splitlines() if l.startswith("FAIL ")]
    summary = next((l for l in r.stdout.splitlines() if "checks," in l), "no summary: " + r.stderr[-300:])
    cases = sorted({l[5:].split(":")[0] for l in fails})
    return name, summary, cases


for name, edits in MUTANTS.items():
    if ONLY and name not in ONLY:
        continue
    n, summary, cases = run(name, edits)
    if isinstance(cases, list) and cases:
        status = "killed "
    elif summary.startswith("no summary"):
        status = "CRASHED"  # the mutant code itself failed; fix the mutant, it says nothing about the cases
    else:
        status = "SURVIVED"
    print(f"{status} | {n} | {summary} | {cases if isinstance(cases, list) else cases}", flush=True)
