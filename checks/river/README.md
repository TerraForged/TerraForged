# Manual river sample reuse regression

After building the NeoForge development classes, run:

```sh
JAVA_HOME=/path/to/jdk21 bash checks/river/run.sh
```

The check uses the production RiverCarver, NoiseLevels and NoiseSample classes with the prepared ModDev runtime classpath. It compares stale masks against fresh samples without modifying the prepared terrain inputs. It is excluded from the build pipeline.

`--baseline` compiles RiverCarver from pre-fix commit `f0efb1117643be6cd42a5c7d75a572df60157749`; override with `RIVER_BASELINE_REF` if needed. It fails on a reused zero mask while the fixed working-tree mode passes, demonstrating the historical defect.
