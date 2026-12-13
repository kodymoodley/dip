# Proofs used by the specification

These results were proved while writing [algorithms.md](algorithms.md). They are not in the papers. **Status:** the library assumes they are correct (decision of 2026-12-06), but an author has not checked them yet. Each section names the part of the specification that depends on it.

Notation as in algorithms.md. An interpretation with an order means a preferential interpretation: a classical interpretation with a strict partial order ≺ on its elements that is smooth (every non-empty set of elements has least elements, here written min). A ranked interpretation is one where the order comes from a level function: x ≺ y exactly when x is on a lower level than y. A defeasible subsumption E ⊑~ F holds when min(E) ⊆ F.

## 1. Computing preferential closure (algorithms.md, Section 6.3)

**Claim.** Let K′ = K ∪ {C ⊑~ ¬D}. Then C ⊑~ D is in the preferential closure of K exactly when rank(C) = ∞ in K′, with the ranking of K′ computed from scratch.

**Step 1.** Preferential entailment of a defeasible subsumption equals entailment over ranked models (TOCL Lemma 6). So it is enough to show that every ranked model of K satisfies C ⊑~ D exactly when C is empty in every ranked model of K′.

**Step 2, first direction.** Suppose every ranked model of K satisfies C ⊑~ D, and let R be a ranked model of K′. R is a model of K, so min(C) ⊆ D. R also satisfies C ⊑~ ¬D, so min(C) ⊆ ¬D. Then min(C) is empty, and by smoothness C is empty in R.

**Step 2, second direction.** Suppose some ranked model R of K has a least C-element x with x ∉ D. Build R′ with the same domain and the same interpretation of names, and move only x: if y ≠ x is on level k in R, put it on level 2k in R′, and if x is on level k in R, put it on level 2k − 1 in R′. (If the definition in use asks that no level be empty, number the non-empty levels again in order. That does not change the order.)

1. *R′ keeps every comparison of R.* If w is on a lower level than z in R, then w is also lower in R′. This holds in all three cases: neither is x, w is x, or z is x.
2. *So R′ is a model of K.* Concepts mean the same as in R, so T holds. For a default E ⊑~ F of K, take z in min(E) for R′. No E-element is below z in R′, and by point 1 no E-element is below z in R either. So z is in min(E) for R, which is inside F.
3. *In R′, x is the only least C-element.* Nothing below x in R′ is in C, because the elements below x in R′ are exactly those below x in R, and x was a least C-element there. Every other C-element y was on a level at least as high as x in R, so it is on level 2k or higher in R′, above x.
4. So in R′, min(C) = {x}, and x ∉ D. R′ satisfies C ⊑~ ¬D, so R′ is a model of K′ in which C is not empty.

**Step 3.** C is empty in every ranked model of K′ exactly when rank(C) = ∞ in K′ (TOCL Lemma 10), and the ranking of Section 4, which repeats until no default becomes totally exceptional, computes this rank.

## 2. Defeasible disjointness and equivalence (algorithms.md, Section 2)

The definitions are from Moodley's thesis, Section 4.7: C and D are defeasibly equivalent when min(C) = min(D) (Definition 53), and defeasibly disjoint when min(C) ∩ min(D) is empty (Definition 54).

**Disjointness.** Thesis Lemma 23: min(C) ∩ min(D) is empty exactly when C ⊔ D ⊑~ ¬(C ⊓ D) holds. The thesis states it for ranked interpretations. The proof given there uses only smoothness, so it holds in every interpretation with an order. Checked; no changes needed.

**Equivalence: the pair.** min(C) = min(D) exactly when both C ⊑~ D and D ⊑~ C hold. The thesis says this without proof.

- If min(C) = min(D), then min(C) = min(D) ⊆ D, and min(D) = min(C) ⊆ C.
- Suppose min(C) ⊆ D and min(D) ⊆ C, and let x be in min(C). If some D-element y were below x, smoothness gives a least D-element z with z = y or z below y. Then z is in C because min(D) ⊆ C, and z is below x, which contradicts x being a least C-element. So x is a least D-element. The same argument the other way round gives min(D) ⊆ min(C).

**Equivalence: one default.** min(C) = min(D) exactly when C ⊔ D ⊑~ C ⊓ D holds.

- Suppose min(C) = min(D) and let x be in min(C ⊔ D). Say x is in C (the case of D is the same). No element of C ⊔ D is below x, so x is in min(C) = min(D), and so x is in D as well.
- Suppose min(C ⊔ D) ⊆ C ⊓ D and let x be in min(C). If some D-element y were below x, smoothness gives a least element z of C ⊔ D with z = y or z below y. Then z is in C ⊓ D, so z is a C-element below x, a contradiction. So x is in min(C ⊔ D), and so in D. Nothing in D is below x, so x is in min(D). The other inclusion is the same.

For n classes, the same argument shows that min(C₁) = … = min(Cₙ) exactly when C₁ ⊔ … ⊔ Cₙ ⊑~ C₁ ⊓ … ⊓ Cₙ holds. Disjointness of n classes is not one default: min(Cᵢ) ∩ min(Cⱼ) depends on the least elements of Cᵢ ⊔ Cⱼ, not of the union of all n classes. So it is one default per pair.

These equivalences hold in every model, so preferential and rational closure give the same answers for each choice of form. Lexicographic and relevant closure depend on how the defaults are written. Using one default per equivalence axiom, and one per pair for disjointness, is a choice: it makes each axiom (or pair) count once.

## 3. Queries about individuals (algorithms.md, Section 7)

Throughout, T* has no nominals, as in ALC. Adding assertions to A_D can only make fewer sets of defaults fit, because a set that is inconsistent stays inconsistent when more is added. Call this *monotonicity*.

**3.1 Each closure's choice contains the rational choice.** Fix a subject and its fits test, and let Eᵢ be the rational choice: the least i such that Eᵢ fits.

- *Lexicographic.* Eᵢ fits, so every basis S has a count vector at least that of Eᵢ, compared from rank n down. At rank n, Eᵢ contains all of Dₙ, so S must too. Going down rank by rank to rank i, S must contain all of Dⱼ for each j ≥ i. So S ⊇ Eᵢ.
- *Relevant.* Every justification J is a set that does not fit, while Eᵢ fits, so J is not inside Eᵢ. So J has an element below rank i, and its minimum rank is below i. Then k, the largest of these minimum ranks, is below i. Basic relevant closure removes only defaults of rank ≤ k, and minimal relevant closure removes only defaults at the minimum rank of some justification, so neither removes anything from Eᵢ.

**3.2 The ABox built so far stays consistent.** T* ∪ A is consistent (Section 5), so the empty set fits the first individual. For rational and lexicographic closure, the chosen set fits by construction. For relevant closure, the kept set loses at least one element of every justification: each justification has an element at its minimum rank, which is ≤ k for basic and is in M for minimal. If the kept set did not fit, it would contain a smallest subset that does not fit. That subset is a justification, which is impossible. So the kept set fits, and A_D stays consistent at every step.

**3.3 Clusters.** Let A₁ and A₂ be ABoxes with no individuals in common. In ALC without nominals, T ∪ A₁ ∪ A₂ is consistent exactly when T ∪ A₁ and T ∪ A₂ both are: the disjoint union of a model of each is a model of both, because ALC concepts are preserved under disjoint unions. Likewise T ∪ A₁ ∪ A₂ ⊨ D(a), for a in A₁, exactly when T ∪ A₁ ⊨ D(a), provided T ∪ A₂ is consistent. So whether a set fits an individual depends only on the part of A_D about its cluster, and so do the conclusions about it. The extensions are therefore all combinations of the extensions of each cluster, for every closure.

This needs the question to be an ALC concept too. A question D that names an individual b, such as `r value b`, is not one, and its conclusions about a can depend on b's cluster as well; that cluster is then included. A question that uses the universal role, such as `topObjectProperty some C`, is not preserved under disjoint unions at all: it holds for a when some element anywhere is a C. Its conclusions can depend on every cluster, so all of them are included.

**3.4 An individual with no role assertions.** Let a appear in no role assertion, and let C be the conjunction of its concept assertions. By 3.3, a is a cluster of its own, and the part of A_D about it is {C(a)} at the time its defaults are chosen. T* ∪ {C(a), (⊓S̄)(a)} is consistent exactly when C ⊓ ⊓S̄ is satisfiable with respect to T*, which is the fits test for the concept C. So every closure chooses for a exactly what it chooses for C, whatever the order. The conclusion D(a) follows from T* ∪ {C(a), (⊓S̄)(a)} exactly when T* ⊨ C ⊓ ⊓S̄ ⊑ D. For lexicographic closure, the extensions run through all bases, so "in every extension" is "for every basis", as in Section 6.5.

**3.5 Individuals not named in A.** Such an individual x is a cluster of its own with no assertions, so a set S fits x exactly when ⊓S̄ is satisfiable with respect to T*, which is the fits test for ⊤. In rank normal form, D* itself fits ⊤: otherwise ⊓D̄* ⊓ E would be unsatisfiable for every antecedent E, every default would be exceptional, and the ranking would have found them all to have infinite rank. So rational closure chooses E₀ = D*. Lexicographic closure has the single basis D*. Relevant closure finds no justifications and keeps D*. All four agree: x is presumably C exactly when T* ⊨ ⊓D̄* ⊑ C.

**3.6 The single-extension shortcut for lexicographic closure.** Suppose every individual a has exactly one basis S_a against A alone, and that A together with all (⊓S̄_a)(a) is consistent with T*. Take any order, and look at an individual b, with A_D made of A and the defaults of the individuals before it. By the assumption, S_b still fits. By monotonicity, every set that fits now also fitted against A. Since S_b was the only largest set then, it is the only largest set now. So every order gives the same extension. The same argument with "least fitting Eᵢ" in place of "largest" is the paper's argument for rational closure. It fails for relevant closure, because new justifications can appear as A_D grows and remove defaults from S_b.

**3.7 The strength order fails for individuals.** Case `abox-strength-order-fails`: T has Penguin ⊑ Bird. The defaults are Bird ⊑~ Flies, Bird ⊑~ ∀eats.¬Swims and Fish ⊑~ Swims on rank 0, and Penguin ⊑~ ¬Flies on rank 1. A = {Penguin(a), Fish(b), eats(a, b)}.

- Rational closure. With a first, the rank-0 defaults make a fly and not fly, so a gets E₁ = {Penguin ⊑~ ¬Flies}. Then b gets E₀ and swims. With b first, b gets E₀ and swims, and a again gets E₁. There is one extension, and b : Swims holds in it.
- Lexicographic closure with a first. Rank 1 fits. At rank 0, Bird ⊑~ Flies cannot be added, but the other two can, so a gets ∀eats.¬Swims and b does not swim. Then Fish ⊑~ Swims cannot be added for b. So b : Swims does not hold in this extension, and it is not in every extension. Basic and minimal relevant closure give the same: a's only justification is {Bird ⊑~ Flies, Penguin ⊑~ ¬Flies}, so only Bird ⊑~ Flies is removed for a.

So b : Swims holds in every extension under rational closure but not under the three closures that are stronger for concepts.
