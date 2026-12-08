#!/usr/bin/env bash
# Runs the JMH benchmarks, or with "counts" the reasoner-load counts.
# Needs JDK 25 (JAVA_HOME); the Maven wrapper downloads Maven. Other arguments go to JMH, for
# example: bash dip-benchmarks/run.sh RankingBenchmark -f 1
set -euo pipefail

cd "$(dirname "$0")"
../mvnw -B -q -f ../pom.xml -pl dip-benchmarks -am install -DskipTests
../mvnw -B -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt
sep=":"; [[ "${OS:-}" == "Windows_NT" ]] && sep=";"
cp="target/classes${sep}$(cat target/cp.txt)"
if [[ "${1:-}" == "counts" ]]; then
  java -cp "$cp" io.github.kodymoodley.dip.benchmarks.LoadCounts
else
  java -cp "$cp" org.openjdk.jmh.Main "$@"
fi
