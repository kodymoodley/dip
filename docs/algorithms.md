# DIP reasoning: specification

This document says what the rewritten reasoner must compute. Each part names the paper definition it follows. Where the papers leave a choice open, the choice is marked **Decision** and listed again at the end. Where the legacy code differs, see [audit.md](https://github.com/kodymoodley/dip/blob/main/docs/audit.md).

## Sources

| Short name | Paper |
|---|---|
| TOCL | Britz, Casini, Meyer, Moodley, Sattler, Varzinczak. *Principles of KLM-style Defeasible Description Logics.* ACM TOCL 22(1), 2020. |
| RelC | Casini, Meyer, Moodley, Nortjé. *Relevant Closure: A New Form of Defeasible Reasoning for Description Logics.* JELIA 2014. |
| ABox | Casini, Meyer, Moodley, Varzinczak. *Nonmonotonic Reasoning in Description Logics: Rational Closure for the ABox.* DL 2013. |
| ISWC | Casini, Meyer, Moodley, Sattler, Varzinczak. *Introducing Defeasibility into OWL Ontologies.* ISWC 2015. |
| Lehmann | Lehmann. *Another Perspective on Default Reasoning.* AMAI 15(1), 1995 (cited by RelC for lexicographic closure). |
| Thesis | Moodley. *Practical Reasoning for Defeasible Description Logics.* PhD thesis, University of KwaZulu-Natal, submitted November 2015. |

## 1. Notation

- A knowledge base is K = ⟨T, D, A⟩: T is a set of strict TBox and RBox axioms, D a finite set of defaults C ⊑~ D, A a set of ABox assertions.
- The **materialisation** of a default C ⊑~ D is the concept ¬C ⊔ D. For a set of defaults S, ⊓S̄ is the conjunction of their materialisations, and ⊓∅̄ = ⊤ (TOCL Definition 25).
- ⊨ is classical entailment, decided by an OWL 2 DL reasoner. The definitions below hold for any DL the reasoner supports; the papers prove them for ALC and state they carry over up to SHIQ (ISWC Section 2.2). Strict axioms outside ALC (role inclusions, transitivity and so on) are background knowledge in every check.

## 2. Reading a knowledge base from OWL

- An axiom is defeasible when it carries the annotation property `http://cair.org.za/defeasible` with a literal whose text, after removing spaces at either end, is `true` in any capitalisation (`true`, `True`, `TRUE`, …) or `1`. The datatype does not matter: `xsd:boolean`, a plain literal or any other. `true` and `1` are the two ways to write true in `xsd:boolean`. Any other value, such as `false`, `0` or `yes`, and any other annotation, leaves the axiom strict. (Property decided 2026-12-06; values decided 2026-12-06. The legacy plugin used `http://cair.za.net/defeasible`, the old CAIR address.)
- D is a set: identical defaults count once. This matters for lexicographic closure, which counts defaults.
- A defeasible `SubClassOf(C D)` is the default C ⊑~ D.
- Defeasible `DisjointClasses` and `EquivalentClasses` follow Moodley's thesis, Section 4.7 (decided 2026-12-06; proofs in [proofs.md](proofs.md), Section 2):
  - `DisjointClasses(C₁ … Cₙ)` gives the default Cᵢ ⊔ Cⱼ ⊑~ ¬(Cᵢ ⊓ Cⱼ) for each pair i < j. One pair holds when no element is both a least Cᵢ-element and a least Cⱼ-element (Definition 54, Lemma 23). This is weaker than Cᵢ ⊑~ ¬Cⱼ: preferential closure does not derive Cᵢ ⊑~ ¬Cⱼ from it (case `defeasible-disjoint-equivalent`). The default's rank is rank(Cᵢ ⊔ Cⱼ), the lower of rank(Cᵢ) and rank(Cⱼ). So rational closure derives Cᵢ ⊑~ ¬Cⱼ when rank(Cᵢ) ≤ rank(Cⱼ), and may not when rank(Cᵢ) is higher.
  - `EquivalentClasses(C₁ … Cₙ)` gives the one default C₁ ⊔ … ⊔ Cₙ ⊑~ C₁ ⊓ … ⊓ Cₙ. It holds when the least Cᵢ-elements are the same for every i (Definition 53), which is the same as Cᵢ ⊑~ Cⱼ for every i and j.
  - Each axiom, or each pair for disjointness, is one default, so lexicographic closure counts it once.
  - OWLAPI changes these axioms when it reads or makes them, and DIP reads the axiom as OWLAPI holds it. OWLAPI keeps each class once, so `EquivalentClasses(C C)` becomes `EquivalentClasses(C)`, which gives C ⊑~ C; that default always holds. OWLAPI writes `DisjointClasses(C C)` as `DisjointClasses(owl:Thing C)`, which gives ⊤ ⊑~ ¬C rather than C ⊑~ ¬C. DIP cannot tell the two apart, so it does not try (found 2026-12-09).
  - Any other defeasible axiom type is rejected with a clear error that names the axiom.
- Every other logical TBox or RBox axiom is strict. Class and property assertions form the ABox.

## 3. Exceptionality

A concept C is **exceptional** for ⟨T, S⟩ when T ⊨ ⊓S̄ ⊑ ¬C, which is the same as T ⊨ ⊓S̄ ⊓ C ⊑ ⊥ (TOCL Lemma 11 and ComputeRanking; RelC Proposition 1). A default is exceptional when its antecedent is.

This check is **local**: the materialisations apply to the element being tested, not to every element. The older global check, T ∪ {⊤ ⊑ m | m ∈ S̄} ⊨ ⊤ ⊑ ¬C (Casini and Straccia 2010), gives different answers when roles are involved. TOCL Section 5.2 explains why the local check is the correct one. Every place in this specification that uses materialisations uses them locally.

`Exceptional(T, S)` = the defaults in S whose antecedent is exceptional for ⟨T, S⟩.

**Allowed optimisation** (ISWC Lemma 1): a concept that is satisfiable with respect to T ∪ D′, where D′ replaces each default by its classical subsumption, can never be exceptional. Only antecedents that are unsatisfiable in T ∪ D′ need the check.

## 4. Ranking

Follows `ComputeRanking` in TOCL Section 5.2 (and ISWC Section 2.2).

```
T* := T;  D* := D
repeat
    E₀ := D*;  Eᵢ₊₁ := Exceptional(T*, Eᵢ)   until Eₘ₊₁ = Eₘ
    D∞ := Eₘ
    T* := T* ∪ { C ⊑ D | C ⊑~ D ∈ D∞ };  D* := D* \ D∞
until D∞ = ∅
ranks: Dⱼ := Eⱼ \ Eⱼ₊₁   for j = 0 … m−1,   n := m − 1
```

- The outer loop must repeat. Moving D∞ into T* can make further defaults totally exceptional. TOCL Example 4 and ISWC Example 2 need two or three passes.
- Adding C ⊑ D for each infinite-rank default and adding C ⊑ ⊥ give the same result, because together these axioms make every such C unsatisfiable. TOCL uses C ⊑ D.
- The result is a knowledge base in **rank normal form**: T* holds all the strict knowledge, including what was hidden in D, and D* = D₀ ∪ … ∪ Dₙ has no defaults of infinite rank. K and ⟨T*, D*⟩ have the same ranked models (TOCL Lemma 12).
- The output of ranking is T*, the ranks D₀ … Dₙ, and the set of defaults found to have infinite rank (shown to users as "totally exceptional").
- The ranking depends only on T and D, not on A. The library can save it and read it back for the same T and D; the file format is in [ranking-format.md](ranking-format.md).

Eᵢ below always means Dᵢ ∪ … ∪ Dₙ, with Eₙ₊₁ = ∅.

### Rank of a concept

rank(C) is the least i in 0 … n+1 such that T* ⊭ ⊓Ēᵢ ⊓ C ⊑ ⊥, and ∞ if there is none, that is if T* ⊨ C ⊑ ⊥.

This follows TOCL Definition 26, read with Eₙ₊₁ = ∅ as the last element of the sequence. Without that element, a satisfiable concept that conflicts with every rank would get ∞, which contradicts TOCL Lemma 10. Definition 27 already treats the empty set this way. Example: in `strict-exception`, Penguin conflicts with rank 0 only through a strict axiom, so rank(Penguin) = 1 = n + 1.

The legacy plugin added a dummy default C ⊑~ ⊤ for the left-hand side of strict axioms, so that such classes appear in the ranking. With rank(C) available for any concept, that is not needed.

## 5. Consistency

K is consistent when T* is consistent and, if A is not empty, T* ∪ A is consistent (ABox Lemma 1, applied after ranking; TOCL Lemma 12).

- Consistency of the classical translation T ∪ D′ is **not** the right test. With roles, T ∪ D′ can be inconsistent while K has a ranked model (case `role-consistency`).
- The reasoner reports an inconsistent knowledge base explicitly. It must not return "everything follows" without saying why.

## 6. Queries about concepts

### 6.1 Classical queries

C ⊑ D holds in every closure exactly when T* ⊨ C ⊑ D (TOCL Corollary 3; RelC Proposition 3).

### 6.2 Unsatisfiable antecedents

If T* ⊨ C ⊑ ⊥, then C ⊑~ D holds in every closure for every D. Check this first: it also avoids a loop that never ends in RelC Algorithms 3 and 4, where the empty set is the only C-justification.

### 6.3 Preferential closure

TOCL Definitions 10 and 11: C ⊑~ D is in the preferential closure when every preferential model of K satisfies it. It is monotonic and the weakest of the five closures. It satisfies Ref, LLE, RW, And, Or, CM and Cut, but not RM. So a subclass does not inherit the typical properties of its superclass (TOCL Example 2: Penguin ⊑~ HasWings does not follow).

**How to compute it.** C ⊑~ D is in the preferential closure exactly when rank(C) = ∞ in the knowledge base K′ = K ∪ {C ⊑~ ¬D}. That is: add the default C ⊑~ ¬D, run the ranking of Section 4 on K′ from scratch, and check whether T′* ⊨ C ⊑ ⊥. The ranking cannot be reused, because the added default can change it.

The papers do not give this procedure. [proofs.md](proofs.md), Section 1, has the full proof, which the library assumes is correct until an author checks it. In short, it follows from three steps:

1. Preferential entailment equals modular entailment (TOCL Lemma 6).
2. K ⊨ C ⊑~ D in every modular model exactly when K′ ⊨ C ⊑ ⊥ in every modular model. *If:* in a model of K′, the least C-elements would have to be both D and ¬D, so there are none, and C is empty. *Only if:* suppose a modular model of K has a least C-element x that is not D. Change only the order: put x alone on a new level just below its old level, and leave every other element where it was. The interpretation of concepts does not change, so T still holds. The elements below x are the same as before, and every other element has at least the same elements below it as before. So for a default E ⊑~ F of K, every least E-element of the new model was a least E-element of the old one, and is in F. Now x is the only least C-element, and x ∉ D, so C ⊑~ ¬D holds and C is not empty. So K′ ⊭ C ⊑ ⊥.
3. K′ ⊨ C ⊑ ⊥ in every modular model exactly when rank(C) = ∞ in K′ (TOCL Lemma 10).

Classical queries are answered as in Section 6.1.

### 6.4 Rational closure

TOCL Definition 27 (RelC Algorithm 1, ISWC `RationalClosure`):

C ⊑~ D holds when T* ⊨ ⊓Ēᵢ ⊓ C ⊑ D, with i = rank(C).

Because E₀ ⊇ E₁ ⊇ …, the test T* ⊨ ⊓Ēᵢ ⊓ C ⊑ ⊥ can only change from true to false as i grows. So rank(C) can be found by binary search over i.

### 6.5 Lexicographic closure

RelC Definition 7, after Lehmann 1995. For S ⊆ D*, count kⱼ(S) = |S ∩ Dⱼ|. Compare two subsets by (kₙ, kₙ₋₁, …, k₀) lexicographically, **highest rank first**. A **basis** for C is a subset S with T* ⊭ ⊓S̄ ⊓ C ⊑ ⊥ that is maximal in this order.

C ⊑~ D holds when T* ⊨ ⊓S̄ ⊓ C ⊑ D for every basis S for C.

- Highest rank first is required. Comparing rank 0 first would make lexicographic closure weaker than rational closure on some inputs (case `lc-priority`), which contradicts the paper statement that it is stronger. RelC prints the tuple as [k₀ … kₙ, k∞]; this specification reads it as most significant on the right, as in Lehmann 1995.
- Bases can be computed rank by rank, from n down to 0. At each rank, try every partial basis chosen so far, and keep only the extensions whose new subset is the **largest over all partial bases**, not the largest for each partial basis separately. A tie at a higher rank is decided by the lower ranks (case `lc-tie-lower-rank`). Ties that survive to rank 0 give several bases.
- "Largest" means the most defaults, not maximal by inclusion (case `lc-cardinality`).
- In rank normal form k∞ is always 0 and can be ignored.

### 6.6 Relevant closure

RelC Section 4.

A **C-justification** is a set J ⊆ D* such that T* ⊨ ⊓J̄ ⊑ ¬C and no proper subset of J has this property (RelC Definition 3 and Corollary 1). This is a local check as in Section 3. Justifications must be computed with T* fixed as background, over the defaults only. One way: add a fresh class X and one axiom X ⊑ mᵢ for each default, then find the minimal sets of these axioms that entail X ⊑ ¬C, keeping T* fixed. With X fresh, that matches the local check.

**Basic relevant closure** (RelC Algorithm 3): let J₁ … Jₘ be all C-justifications and R = J₁ ∪ … ∪ Jₘ.

```
D' := D*;  X := ∅;  i := 0
while some Jⱼ has Jⱼ ∩ X = ∅  and  D' ≠ ∅  and  i ≤ n:
    D' := D' \ (R ∩ Dᵢ);  X := X ∪ (R ∩ Dᵢ);  i := i + 1
C ⊑~ D holds when T* ⊨ ⊓D̄' ⊓ C ⊑ D
```

**Minimal relevant closure** (RelC Algorithm 4): the same loop with Mⱼ = Jⱼ ∩ D_{min rank of Jⱼ} in place of Jⱼ, and M = M₁ ∪ … ∪ Mₘ in place of R.

Both loops can be stated more directly:

- Minimal relevant closure removes exactly M. Each Mⱼ lies in a single rank, so the loop stops once every rank that contains part of M has been processed.
- Basic relevant closure removes R ∩ (D₀ ∪ … ∪ D_k), where k is the largest of the minimum ranks of the justifications. It does **not** always remove all of R.

The guard i ≤ n is not in the paper. It only matters when the empty set is a justification, and Section 6.2 handles that case first.

### 6.7 Known properties (used as tests)

- Strength: preferential ⊆ rational ⊆ basic relevant ⊆ minimal relevant ⊆ lexicographic. The first step holds because rational closure is a rational, and so preferential, theory that contains K (TOCL Lemma 4 and Section 5); the others are RelC Propositions 2 and 5. Every inclusion can be strict.
- So a query has one of exactly six answer patterns over the five closures, written weakest first: `00000`, `00001`, `00011`, `00111`, `01111`, `11111`. Any other pattern is a bug. The test runner checks this for every query, for both the expected and the computed answers.
- All five agree on classical queries (TOCL Lemma 10 and Corollary 3; RelC Proposition 3). With no defaults, all five are classical entailment.
- Preferential closure satisfies Ref, LLE, RW, And, Or, CM and Cut but not RM (TOCL Section 4; case `preferential-vs-rational`).
- Rational and lexicographic closure satisfy all KLM properties, including RM (TOCL Section 5; RelC Section 7).
- Basic and minimal relevant closure satisfy Cons, Ref, LLE, And and RW, but not always Or, CM or RM (RelC Proposition 4). RelC gives no counterexamples; cases `relevant-fails-cm-rm` and `relevant-fails-or` supply them. In each, adding a conclusion or a disjunct to the antecedent creates a new justification that removes a default the original query kept.
- Known limitation of all five: a default is applied only to the element being described, not to its role successors (TOCL end of Section 5.2, after Pensel and Turhan; case `boss-worker`).

### 6.8 Typical superclasses

The plugin shows, for a class expression C, the named classes D with C ⊑~ D ("typical") and with C ⊑ D ("strict"). The library does not compute these yet; the Protégé plugin (project 2) will, and this section says how. Compute them with the local form:

- For rational closure: add a fresh class Q with Q ≡ ⊓Ēᵢ ⊓ C, where i = rank(C), to T*, and read off the named superclasses of Q.
- For lexicographic closure: intersect the superclass sets over all bases.
- For relevant closure: use ⊓D̄' ⊓ C with the D′ from Section 6.6.

Do **not** add ⊤ ⊑ ⊓Ēᵢ to the TBox. That applies the defaults to every element, which can derive things rational closure does not, and can even make C unsatisfiable (legacy bug, case `boss-worker`).

## 7. Queries about individuals

ABox Section 3 defines this for rational closure. This specification uses the same construction for basic relevant, minimal relevant and lexicographic closure. The papers do not define these three for individuals: ABox Section 5 and RelC Section 8 leave them as future work, and Moodley's thesis (Sections 2.8.4 and 8) leaves ABox reasoning out. There is no ABox procedure for preferential closure (Section 10). The ranking is computed first, so T* and D₀ … Dₙ are fixed. Write O for the individuals named in A.

**What a closure chooses.** Every closure in Section 6 uses its subject only through one test: whether a set S ⊆ D* **fits** the subject.

- For a concept C, S fits when T* ⊭ ⊓S̄ ⊓ C ⊑ ⊥ (Section 3).
- For an individual a, given the ABox A_D built so far, S fits when T* ∪ A_D ∪ {(⊓S̄)(a)} is consistent.

From this test each closure chooses the defaults to apply to the subject:

- rational closure: Eᵢ for the least i in 0 … n+1 such that Eᵢ fits (for a concept, i = rank(C));
- lexicographic closure: each basis, that is each fitting set that is largest in the order of Section 6.5. There can be several;
- basic and minimal relevant closure: D* minus the defaults that Section 6.6 removes, where the justifications are the minimal sets that do not fit.

**Extension for a linear order s = ⟨a₁ … a_k⟩ of O:**

```
A_D := A
for j = 1 … k:
    take a set S that the closure chooses for aⱼ, using the test for individuals with A_D;
    add (⊓S̄)(aⱼ) to A_D, or nothing if S is empty
the extension is A_D
```

When lexicographic closure offers several bases for aⱼ, each one starts its own extension. For rational closure this is exactly ABox Definition 6, with δᵢ = ⊓Ēᵢ. The paper assumes some δᵢ is always consistent. When none is (case `abox-no-default-applies`), the least fitting set is Eₙ₊₁ = ∅ and the individual gets no default.

**Conclusions.** a is presumably C in an extension A_D when T* ∪ A_D ⊨ C(a). The library answers:

- **in every extension** (the skeptical relation ⊢ᵣ in ABox Section 3; this is the default answer), and
- **in some extension** (useful for explaining results; the legacy plugin calls these "plausible" instances).

Two different orders or choices can give the same extension. The library counts distinct extensions.

**Properties:**

- A_D stays consistent, because T* ∪ A is consistent (Section 5) and every chosen set fits. For relevant closure, every justification loses at least one default, so the kept set contains no set that does not fit, and so it fits.
- **An individual with no role assertions** is answered like a concept. If a appears in no role assertion and C is the conjunction of its concept assertions, then a is presumably D in every extension exactly when C ⊑~ D holds in the same closure, because the two fits tests agree. The runner checks this for every defeasible query in the test cases.
- **Individuals not named in A** (ABox, end of Section 3): when neither T* nor the question has nominals, such an individual is answered like the concept ⊤. rank(⊤) = 0 in rank normal form, so E₀ = D* fits ⊤, and all four closures choose D*. They agree: x is presumably C exactly when T* ⊨ ⊓D̄* ⊑ C. The library computes this by giving x the set the closure chooses for it at the end of each extension. When T* has no nominals, that set is D* and the answers are the ones above.
- **Individuals named only in the question** get no defaults. Only the individual the question is about is given its defaults when the assertions do not name it. Another individual that the question names, such as c in a : `not (r value c)`, is treated as unknown: nothing typical is assumed about it. So with ⊤ ⊑~ Friendly and (∀r.¬Friendly)(a), c : Friendly holds in every extension, but a : `not (r value c)` does not, because nothing rules out that c is an unfriendly r-successor of a. **Decision (2026-12-10):** keep this rule and state it as a limitation.
- Only named individuals get defaults. Anonymous individuals in A take part in the consistency checks but are never given defaults, and the library's questions are about named individuals.
- **The strength order of Section 6.7 does not hold for individuals.** For one individual and the same A_D, each closure chooses a superset of the rational choice, for the reason given in Section 6.7. But a closure that gives one individual more defaults can block defaults of an individual related to it. In case `abox-strength-order-fails`, rational closure concludes b : Swims in its only extension. The other three closures keep *Bird ⊑~ eats only ¬Swims* for the penguin a, and when a goes first, b does not swim.
- **Clusters** (ABox Proposition 7): individuals connected by role assertions in either direction form a cluster. The choice for an individual depends only on its own cluster, because in ALC an ABox made of parts with no individuals in common is consistent with T* exactly when each part is. So orders only need to range over the individuals of one cluster at a time. The number of orders to try drops from |O|! to the product of the cluster sizes' factorials, and a query about a needs only a's cluster, together with the cluster of each individual the query itself names, such as b in a : `r value b`. This holds for all four closures. It does not hold when T* contains nominals (`ObjectOneOf`, `ObjectHasValue` with an individual), which can connect individuals without role assertions. A nominal inside a class assertion, such as `ClassAssertion(ObjectHasValue(r b) a)`, connects a and b too, so clusters must be built from every individual named in each assertion, not only from role assertions. The question can connect clusters as well: one that uses the top object or data property, such as a : `topObjectProperty some C`, holds for a when any individual is a C, so it needs every cluster (found by code review 5, 2026-12-09; case `abox-top-property-question`).
- **Single extension** (ABox, before Proposition 5): give each individual the set chosen for it against A alone, and then add all of them. If the result is consistent, it is the only extension. This holds for rational closure (the paper), and for lexicographic closure when every individual has exactly one basis against A: adding assertions can only make fewer sets fit, so a set that still fits and was largest stays largest. It is **not** known to hold for relevant closure. More assertions can create new justifications, which remove more defaults. So the library must not use this shortcut for relevant closure.

Proofs of these properties are in [proofs.md](proofs.md), Section 3.

**Semantics.** ABox Definition 5 and Propositions 1 and 6 characterise rational extensions by minimal ranked models. For the other three closures the procedure above is the definition, and no semantic characterisation exists yet (Section 10).

## 8. Performance rules

These are allowed only if they leave every answer unchanged. Each one must be checked against the reference reasoner on random knowledge bases before it is adopted.

Adopted, each checked against the reference reasoner on the test cases and random knowledge bases (Phase 10, 2026-12-08):

- Answer classical checks from one reasoner per T* where possible, instead of building a new ontology for each check.
- Cache the ranking, which depends only on T and D (Section 4; it can be saved, see [ranking-format.md](ranking-format.md)), and cache the answers to fits tests and consistency checks for a fixed T*, up to a fixed number of answers each.
- Use binary search for rank(C) and for the first rank that fits an individual (Section 6.4): Eᵢ₊₁ ⊆ Eᵢ, so once Eᵢ fits, every later set fits.
- Compute ABox extensions per cluster, and answer a question about an individual from its own cluster only, together with the clusters of the individuals the question names. Clusters are used only when nothing but the assertions can link individuals: no nominal in T* or in a default, no top property, no `HasKey` axiom and no SWRL rule. Otherwise all assertions form one cluster. A question that uses the top object or data property involves every cluster.
- Try the single-extension shortcut first (rational and lexicographic closure only, Section 7).
- When the reasoner supports nominals, answer each consistency check about one individual on a reasoner kept for T* ∪ A_D: T* ∪ A_D ∪ {C(a)} is consistent exactly when ObjectOneOf(a) ⊓ C is satisfiable with respect to T* ∪ A_D. The search of Section 7 asks many such checks about the same A_D one after the other, so one reasoner serves them all. A reasoner supports nominals when it answers the nominal question of the basic check (Section 9) correctly; other reasoners load T* ∪ A_D ∪ {C(a)} for each check. The tests about individuals run on both paths. (Decided 2026-12-08.)

Tried and not adopted:

- The ISWC Lemma 1 shortcut (Section 3). In the exceptionality loop of Section 4, a default that is not exceptional leaves the sequence after its first check, so the shortcut cannot save a check; it only adds a reasoner and one check per default. Measured on 2026-12-08 on a chain of 30 kinds: 991 checks with it, 933 without, and the same time. Later changes made the count without it 935 (2026-12-13); `LoadCountsTest` in `dip-benchmarks` keeps every such count from growing.

Not yet allowed:

- **Module pruning:** cutting the ranking down to a STAR locality module of the query signature before answering, as the legacy `pruneIrrelevantAxioms` does on every query. This is only a speed-up: RelC Section 6 calls it "a preliminary optimisation" in its experiments, and the ranking itself is not changed. Moodley's thesis (Section 4.6) argues that it keeps every answer, because each defeasible check is a classical entailment and STAR modules keep all justifications of entailments over the signature. No formal proof is given that this holds for the local checks of Section 3, where the module is taken over the defaults as axioms but the checks apply them as concepts to one element. **Decision (2026-12-06):** the first version of the library has no pruning. It can be added in the performance phase, with a proof or as an option that is off by default, and only after differential tests against the reference reasoner pass.

## 9. Robustness

- **Any sound and complete classical reasoner can be used.** Every defeasible check in this specification is a classical check, so the closures work with any OWL reasoner that is sound and complete for the language of those checks. The caller chooses the reasoner by passing an OWLAPI `OWLReasonerFactory`. HermiT is the default and the one recommended for OWL 2 DL, and the library's tests all run with it. (Decided 2026-12-06.)
- **The reasoner must handle at least ALC.** The checks contain the materialisations ¬C ⊔ D and the query form C ⊓ ¬D, so they use negation and disjunction even when the ontology does not. A reasoner that is complete only for a smaller language, such as an EL reasoner, is not enough, even for an EL ontology. The reasoner must be complete for ALC together with everything the ontology uses.
- **A basic check guards against unsuitable reasoners.** Before using a reasoner, the library asks it a few questions with known answers. The questions use negation, disjunction, both role restrictions and an assertion. A reasoner that gets one wrong or cannot answer is rejected with a clear message. One more question uses a nominal: a reasoner that answers it correctly gets the faster path of Section 8 for questions about individuals, and one that does not is still used, without it. This catches the legacy failure (audit L19): the plugin used whatever reasoner was selected in Protégé, and with "None" selected it silently put every default on rank 0. Protégé's "None" and OWLAPI's structural reasoner both fail the check. Passing it does not prove that a reasoner is complete, so the documentation must say plainly that completeness is the caller's responsibility. The Protégé plugin (project 2) can offer Protégé's selected reasoner, subject to this check.
- HermiT 1.4.5.519 (the newest on Maven Central) crashes with a `NullPointerException` on any class axiom that its simplifier turns into ⊤ ⊑ ⊥, with every OWLAPI 5 version tried (5.1.20 and 5.5.1), because it then builds an empty union. Examples: `SubClassOf(owl:Thing owl:Nothing)`, `SubClassOf(owl:Thing ObjectSomeValuesFrom(r owl:Nothing))`, `SubClassOf(ObjectUnionOf(A owl:Thing) owl:Nothing)`, `SubClassOf(ObjectMinCardinality(0 r) owl:Nothing)`, `EquivalentClasses(owl:Thing owl:Nothing)`. It does not simplify `SubClassOf(owl:Thing ObjectIntersectionOf(A ObjectComplementOf(A)))`. It also crashes, with "operands cannot be null or empty", on any union whose operands all simplify to ⊥, such as `owl:Nothing or not owl:Thing`, in a satisfiability check, in a class assertion or in a class axiom. The materialisation of the default `owl:Thing ⊑~ owl:Nothing` is such a union. So the library simplifies every class expression it builds before giving it to the reasoner: ⊥ is taken out of unions and ⊤ out of intersections, ¬⊤ becomes ⊥ and ¬⊥ becomes ⊤, and restrictions whose filler is ⊤ or ⊥ are reduced where that decides them, at every depth. These are the reductions HermiT makes, so none of these unions is left. Because the trigger in the user's own axioms depends on HermiT's simplifier, no check on our side can catch every case in advance. So when HermiT fails to load a set of axioms, the library tries once more with the class expressions of class axioms and class assertions simplified, every class axiom written as `SubClassOf` axioms, and each `SubClassOf(C D)` split into `SubClassOf(C X)` and `SubClassOf(X D)` for a fresh class X. The two sets have the same consequences in the original vocabulary, and HermiT never simplifies a split axiom to ⊤ ⊑ ⊥. If the second attempt also fails, the library reports a clear error that names the first failure.
- HermiT 1.4.5.519 also answers `isEntailed` wrongly for some class assertions: for one knowledge base found by the random tests, it says C(a) is not entailed while it lists a among the instances of C and finds the axioms inconsistent with (¬C)(a). So neither the library nor the reference reasoner uses `isEntailed`: a subsumption C ⊑ D is checked as the unsatisfiability of C ⊓ ¬D, and an assertion C(a) as the inconsistency of the axioms with (¬C)(a).
- HermiT 1.4.5.519, when given an OWLAPI configuration such as `SimpleConfiguration`, starts a timer thread, and from then on clears the interrupt status of an interrupted thread whenever it is called or disposed of. A question cancelled by interrupting its thread would then run on to the end. So the library gives HermiT its own configuration, which has no timer, checks for an interrupt before every call to the reasoner, and keeps the interrupt status when it disposes of a reasoner, in case another reasoner behaves the same way (found by code review 5, 2026-12-09).
- HermiT accepts datatypes it does not know (for example `DataSomeValuesFrom(p <urn:x>)`) without an error. It throws on malformed literals (`"abc"^^xsd:integer`) and unsupported facets; the library turns these into clear errors.
- An empty conjunction of materialisations is ⊤. Never build an empty `ObjectIntersectionOf` or `ObjectUnionOf`, because OWLAPI 5 rejects them.

## 10. Open decisions

1. The paper issue in the proof of ABox Proposition 4 (see audit.md, finding A13): confirm the reading of Definition 6 used here.

Decided on 2026-12-06:

- Annotation IRI `http://cair.org.za/defeasible` (Section 2).
- Defeasible `DisjointClasses` and `EquivalentClasses` follow Moodley's thesis, Section 4.7 (Section 2).
- ABox reasoning for rational, basic relevant, minimal relevant and lexicographic closure as in Section 7.
- No module pruning in the first version (Section 8).
- The classical reasoner is chosen by the caller; HermiT is the default (Section 9).
- The proofs in [proofs.md](proofs.md) are assumed correct until an author checks them.

Future work, not needed for the library:

- An ABox procedure for preferential closure. Until one exists, the library rejects such queries with a clear error (Section 7).
- A characterisation by models of the ABox procedure for the other three closures, like ABox Proposition 6 for rational closure (Section 7).
