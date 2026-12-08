package io.github.kodymoodley.dip;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLObjectOneOf;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration;

/// HermiT acting like a reasoner without nominals: it refuses any satisfiability question about
/// a class expression that holds a nominal. DIP still accepts it, without the nominal path
/// (docs/algorithms.md, Sections 8 and 9), so tests can run every question on both paths.
final class HermitWithoutNominals extends ReasonerFactory {

  @Override
  public OWLReasoner createReasoner(OWLOntology ontology, OWLReasonerConfiguration config) {
    OWLReasoner hermit = super.createReasoner(ontology, config);
    return (OWLReasoner)
        Proxy.newProxyInstance(
            OWLReasoner.class.getClassLoader(),
            new Class<?>[] {OWLReasoner.class},
            (proxy, method, args) -> {
              if (method.getName().equals("isSatisfiable")
                  && args[0] instanceof OWLClassExpression concept
                  && concept.nestedClassExpressions().anyMatch(OWLObjectOneOf.class::isInstance)) {
                throw new UnsupportedOperationException("This reasoner does not support nominals");
              }
              try {
                return method.invoke(hermit, args);
              } catch (InvocationTargetException e) {
                throw e.getCause();
              }
            });
  }
}
