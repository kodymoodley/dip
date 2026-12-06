package io.github.kodymoodley.dip;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration;

/// HermiT, counting the reasoners it creates and disposes of, and failing once on request.
///
/// Each reasoner is wrapped so that calls to `dispose` can be counted. OWLReasoner has dozens of
/// methods, so the wrapper is a dynamic proxy rather than a hand-written class.
final class RecordingHermitFactory extends ReasonerFactory {

  int created;
  int disposed;

  /// Thrown by the next call to `createReasoner`, then cleared.
  @Nullable RuntimeException failOnCreate;

  /// Thrown by the first consistency check of the next reasoner created, then cleared.
  @Nullable RuntimeException failOnFirstCheck;

  @Override
  public OWLReasoner createReasoner(OWLOntology ontology, OWLReasonerConfiguration config) {
    created++;
    RuntimeException onCreate = failOnCreate;
    if (onCreate != null) {
      failOnCreate = null;
      throw onCreate;
    }
    OWLReasoner hermit = super.createReasoner(ontology, config);
    AtomicReference<@Nullable RuntimeException> onFirstCheck =
        new AtomicReference<>(failOnFirstCheck);
    failOnFirstCheck = null;
    return (OWLReasoner)
        Proxy.newProxyInstance(
            OWLReasoner.class.getClassLoader(),
            new Class<?>[] {OWLReasoner.class},
            (proxy, method, args) -> {
              if (method.getName().equals("dispose")) {
                disposed++;
              }
              if (method.getName().equals("isConsistent")) {
                RuntimeException failure = onFirstCheck.getAndSet(null);
                if (failure != null) {
                  throw failure;
                }
              }
              try {
                return method.invoke(hermit, args);
              } catch (InvocationTargetException e) {
                throw e.getCause();
              }
            });
  }
}
