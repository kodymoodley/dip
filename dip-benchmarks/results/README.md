# Benchmark results

Each file here is the JMH output of one full run, named after the day it ran. Times depend on
the machine, so compare only runs from the same machine, and look at the error column: a result
whose error is close to its score says little.

To add a run, close other programs, then from the repository folder:

```sh
bash dip-benchmarks/run.sh -rf json -rff results/YYYY-MM-DD.json
```

and add a line to the table below. JMH runs each benchmark in 3 fresh JVMs, with 3 warm-up and
5 measured iterations in each (the settings are in the benchmark classes).

| File | Machine | Operating system | Java | Notes |
|---|---|---|---|---|
