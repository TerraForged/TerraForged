# Manual watershed checks and atlas

These checks are outside Gradle and never ship in mod jars. Build the normal NeoForge development artifacts first, then run with JDK 21:

```sh
JAVA_HOME=/path/to/jdk21 bash checks/watershed/run.sh
JAVA_HOME=/path/to/jdk21 bash checks/watershed/run.sh --atlas /absolute/output/directory
```

The script compiles current planner, cache and adapter sources against the existing development classpath in a temporary directory. It removes temporary classes afterward.

For each of three seeds, the checks inspect 25 production plans spanning negative and positive domain coordinates. Assertions cover finite heights/interpolation, parent adjacency and acyclicity, monotone filled elevation, independently verified boundary-connected ocean outlets, exact accumulation conservation, ocean edge continuity, dry-node domain ownership and sampled cross-domain boundaries. Lake levels must exceed ground and equal an actual corner spill. Hashes of all height/filled/parent/flow arrays must match fresh reverse traversal, cache pressure and concurrent access.

The atlas uses production NoiseGenerator, default ModTerrains assets and WATERSHED_V1 with the explicit TerrainLevels no-argument defaults (`autoScale=false`). It includes terrain blending and river/lake carving; it excludes erosion, Minecraft structures and decoration. Overview and detail images are supplemented by crops selected from actual high-flow channels and qualifying deep inland lakes. Dark blue is ocean, bright blue is river, cyan is lake. Adapter lake checks vary incoming ground height and require the resulting water base to retain the planner spill level.

Diagnostic timing reports one cold production sample and 100,000 warm samples after warmup. Per-thread allocated-byte counters are used when available. These are bounded local measurements, not comparative performance claims or full-world generation benchmarks; concurrent workloads must be disclosed.

Final manual validation passed 75 plans / 1,248,075 nodes, 52 actual production sampler cases across fresh reverse traversal, cache pressure and concurrent access, double-coordinate shear roundtrips, and 554 actual adapter lake samples. Sampler cases include selected river/lake/coast points and alternating seeds. The graph and sampler checks run without atlas rendering; adapter spill assertions run with `--atlas`.

The final atlas at `/workspace/scratch/watershed-atlas-v4` includes a `targets.txt` file with selected inverse noise-space channel/lake coordinates. Divide these coordinates by the runtime noise-level frequency before choosing Minecraft world/chunk positions. The atlas is not post-erosion Minecraft terrain. Visual review finds curved domain cuts and smoother channels, while separated island groups and some angular junctions remain design limitations.

The recorded v4 trial observed a cold sample around 63 ms with 1,050,264 thread-allocated bytes, followed by 100,000 warm samples around 582 ms with 424 thread-allocated bytes. Other work ran concurrently; these timings are diagnostic only and do not establish throughput improvement. Allocation counters describe that particular sampler workload, not whole-server allocations.
