# Manual active-river topology checks

These checks use compiled production classes and are excluded from Gradle tasks. After building the NeoForge development artifacts, run:

```sh
JAVA_HOME=/path/to/jdk21 bash checks/river-topology/run.sh
JAVA_HOME=/path/to/jdk21 bash checks/river/run.sh
```

The controlled continent supplies fixed cell inputs to the real RiverGenerator. Fixtures check equal-low-neighbor tie selection, reciprocal midpoint connections with identical height/radius bits, absence of a phantom incoming connection, plateau termination, a local sink, unique downstream selection, ocean extension and isolated coastal-source culling. No routing algorithm is substituted.

The sampled check uses a 49×49 finite cell area for seeds `846731092`, `-17359241` and `0`, with production continent/config classes. It checks adjacency and cycles, allowing self sinks and paths exiting the sampled area. Ordered river/lake node records must match a fresh generator queried in reverse order and the original generator after 8,192 distant cache-pressure requests. This validates sampled cases, not a global graph proof. Supply an integer radius as an optional argument for a larger manual run.

Validated results: all controlled fixtures passed; 2,401 cells per seed with 660, 771 and 765 active river cells respectively passed reverse/cache-pressure checks. Existing reused-sample river checks passed all 32 cases.

The regression control compiles the actual pre-fix RiverGenerator from commit `9fa22168f0c675a5e55c17f8ba11613b7be7499b` into a temporary directory:

```sh
JAVA_HOME=/path/to/jdk21 bash checks/river-topology/run.sh --baseline
```

It is expected to fail at `River join mismatch at 1,0 endpoint 0.5,0.0`, demonstrating the phantom incoming midpoint. Override `RIVER_BASELINE_REF` to select another historical revision. Temporary class files are removed on exit. No server or Minecraft registry bootstrap is required; explicit production-default noise levels avoid unrelated registry initialization.
