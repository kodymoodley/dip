package io.github.kodymoodley.dip;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.reasoner.OWLReasoner;
import org.semanticweb.owlapi.reasoner.OWLReasonerConfiguration;

/// HermiT, counting the reasoners it creates and disposes of, and failing or interrupting the
/// thread once on request.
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

  /// Whether the check that throws [#failOnFirstCheck] also interrupts the thread first, as a
  /// reasoner interrupted while it loads might.
  boolean interruptBeforeFailing;

  /// When set, the first consistency check of a reasoner whose ontology this accepts interrupts
  /// the thread after it has finished, as if the interrupt came during the check (HermiT itself
  /// ignores interrupts). Then it is cleared.
  @Nullable Predicate<OWLOntology> interruptDuringCheckOf;

  /// When positive, every consistency check from this one on throws, counting checks from 1
  /// over all reasoners from the time it is set. Set it once, on a new factory.
  int failFromCheckNumber;

  /// Consistency checks counted for [#failFromCheckNumber].
  private int checks;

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
    Predicate<OWLOntology> interruptTarget = interruptDuringCheckOf;
    boolean interruptAfterCheck = interruptTarget != null && interruptTarget.test(ontology);
    if (interruptAfterCheck) {
      interruptDuringCheckOf = null;
    }
    AtomicReference<Boolean> interruptPending = new AtomicReference<>(interruptAfterCheck);
    return (OWLReasoner)
        Proxy.newProxyInstance(
            OWLReasoner.class.getClassLoader(),
            new Class<?>[] {OWLReasoner.class},
            (proxy, method, args) -> {
              if (method.getName().equals("dispose")) {
                disposed++;
              }
              boolean consistencyCheck = method.getName().equals("isConsistent");
              if (consistencyCheck) {
                RuntimeException failure = onFirstCheck.getAndSet(null);
                if (failure != null) {
                  if (interruptBeforeFailing) {
                    Thread.currentThread().interrupt();
                  }
                  throw failure;
                }
                if (failFromCheckNumber > 0 && ++checks >= failFromCheckNumber) {
                  throw new IllegalStateException("check number " + checks + " failed on request");
                }
              }
              Object result;
              try {
                result = method.invoke(hermit, args);
              } catch (InvocationTargetException e) {
                throw e.getCause();
              }
              if (consistencyCheck && interruptPending.getAndSet(false)) {
                Thread.currentThread().interrupt();
              }
              return result;
            });
  }
}
