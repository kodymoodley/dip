#!/usr/bin/env bash
# Runs the JMH benchmarks, or with "counts" the reasoner-load counts.
# Needs JDK 25 (JAVA_HOME); the Maven wrapper downloads Maven. Other arguments go to JMH, for
# example: bash dip-benchmarks/run.sh RankingBenchmark -f 1
# To keep the results with the details of the machine, see dip-benchmarks/results/README.md.
set -euo pipefail

cd "$(dirname "$0")"
# Builds dip-core and this module, and writes the class path, which points at dip-core's jar in
# dip-core/target. Nothing is installed in ~/.m2, so an old dip-core there is never used.
../mvnw -B -q -f ../pom.xml -pl dip-benchmarks -am package dependency:build-classpath \
  -DskipTests -Djacoco.skip=true -Dmdep.outputFile=target/cp.txt
sep=":"; [[ "${OS:-}" == "Windows_NT" ]] && sep=";"
cp="target/classes${sep}$(cat target/cp.txt)"
if [[ "${1:-}" == "counts" ]]; then
  java -cp "$cp" io.github.kodymoodley.dip.benchmarks.LoadCounts
else
  java -cp "$cp" org.openjdk.jmh.Main "$@"
fi
