# Manual watershed checks and atlas

These checks are outside Gradle and never ship in mod jars. Build the normal NeoForge development artifacts first, then run with JDK 21:

```sh
JAVA_HOME=/path/to/jdk21 bash checks/watershed/run.sh
JAVA_HOME=/path/to/jdk21 bash checks/watershed/run.sh --atlas /absolute/output/directory
JAVA_HOME=/path/to/jdk21 bash checks/watershed/run.sh --world /absolute/world.png
```

The script compiles current planner, cache and adapter sources against the existing development classpath in a temporary directory. It removes temporary classes afterward.

For each of three seeds, the checks inspect 25 production plans spanning negative and positive domain coordinates. Assertions cover finite heights/interpolation, parent adjacency and acyclicity, monotone filled elevation, independently verified boundary-connected ocean outlets, exact accumulation conservation, ocean edge continuity, dry-node domain ownership and sampled cross-domain boundaries. Lake levels must exceed ground and equal an actual corner spill. Hashes of all height/filled/parent/flow arrays must match fresh reverse traversal, cache pressure and concurrent access.

The atlas uses production NoiseGenerator, default ModTerrains assets and WATERSHED_V1 at the normal preset's auto-scaled frequency. The standalone runner supplies that exact NoiseLevels configuration reflectively because the full TerrainLevels constructor initializes Minecraft registries unavailable in this runner. Generator logic is unchanged. Renders include terrain blending and river/lake carving, excluding erosion, structures and decoration.

Seeds `846731092`, `-17359241` and `0` each have a continent overview, a 2,500-block watershed view, and a 512-block confluence view with scale bars and coordinates. Two-panel sheets pair each continent with its confluence, marked on the overview. Junction selection requires visible incoming tributaries and an outgoing channel. River widths are sampled directly, without image dilation. Dark blue is ocean, bright blue is river, and cyan is lake.

The revised silhouette validation passed 75 plans / 1,248,075 nodes, 52 actual sampler cases across fresh reverse traversal, cache pressure and concurrent access, shear roundtrips, and 232 lake-spill assertions. The spill regression now runs in SamplerCheck without requiring atlas rendering.

The three-seed outputs are retained under `/workspace/scratch/continent-shapes-final-v2/`. Metadata gives actual world coordinates at normal scaling. These are sampler diagnostics, not post-erosion Minecraft screenshots. Earlier allocation/timing measurements are recorded in the previous watershed validation; no new throughput improvement is claimed for this shape change.

`--world` renders only a 100,000-block-wide view of seed `846731092`, centered at the origin; it does not rerun the checks. The latest image is `/workspace/scratch/continent-shapes-world.png`.
