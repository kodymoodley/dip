DIP computes what follows from an OWL ontology in which some axioms are marked defeasible,
meaning they hold "usually" rather than always. It implements the KLM-style closures for
description logics: preferential, rational, basic relevant, minimal relevant and lexicographic
closure, for classes and (except preferential closure) for individuals.

## Where to start

- [io.github.kodymoodley.dip.KnowledgeBase] reads the strict axioms, the defaults and the
  assertions from an ontology.
- [io.github.kodymoodley.dip.DefeasibleReasoner] ranks the defaults and answers questions in
  each [io.github.kodymoodley.dip.Closure].
- [io.github.kodymoodley.dip.SavedRanking] saves a ranking to a file, so the next run does not
  have to rank the knowledge base again.

```java
OWLOntology ontology =
    OWLManager.createOWLOntologyManager().loadOntologyFromOntologyDocument(new File("birds.owl"));
try (DefeasibleReasoner reasoner = DefeasibleReasoner.of(KnowledgeBase.from(ontology))) {
  if (reasoner.isConsistent()) {
    // Do typical penguins fly, in rational closure?
    boolean penguinsFly = reasoner.entailsDefault(Closure.RATIONAL, penguin, flies);
    // Does Tweety presumably fly, in rational closure?
    boolean tweetyFlies =
        reasoner.entailsInstanceInEveryExtension(Closure.RATIONAL, tweety, flies);
  }
}
```

## More

- The [guide](https://kodymoodley.github.io/dip/docs/guide.html) shows how to mark axioms as
  defeasible and how to use the library and the command-line tool.
- The [specification](https://kodymoodley.github.io/dip/docs/algorithms.html) says what each
  closure computes and which paper definition it follows.
