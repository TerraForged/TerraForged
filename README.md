# TerraForged

TerraForged is a terrain generation mod for Minecraft Java Edition. This branch targets Minecraft **1.21.11** on **NeoForge** and **Fabric**. The [validation record](docs/validation.md) covers the earlier 1.21.1 builds; on 1.21.11 both loaders build and a NeoForge dedicated server has generated a fresh world, and the remaining checks have not yet been repeated. Read the record before using it in an existing world.

The repository contains the mod and its owned Engine, Noise2D and Cereal libraries. Library sources build locally; their origins and licenses are recorded in [libraries/README.md](libraries/README.md).

## Build and run

Use the checked-in Gradle wrapper with JDK 21 and JDK 25 installed. `gradle/gradle-daemon-jvm.properties` runs Gradle itself on JDK 21 whichever JDK launches the wrapper; the code is compiled with the JDK 25 toolchain to Java 21 bytecode. The first build downloads Minecraft, mappings and loader tooling.

| Task | Command |
| --- | --- |
| Both loaders | `bash gradlew build` |
| NeoForge build | `bash gradlew buildNeoForge` |
| Fabric build | `bash gradlew buildFabric` |
| Manual NeoForge data generation | `bash gradlew :NeoForge:runData -PdataOutput=/absolute/output/path` |
| NeoForge client | `bash gradlew :NeoForge:runClient` |
| NeoForge server | `bash gradlew :NeoForge:runServer` |
| Fabric client | `bash gradlew :Fabric:runClient` |
| Fabric server | `bash gradlew :Fabric:runServer` |

The root project is one Gradle build with a `NeoForge` and a `Fabric` subproject; shared code lives in the root `src`. Both loader jars are written to `build/libs`. Install the artifact matching your loader. Fabric also requires Fabric API (built against 0.141.7+1.21.11). Development runs use `run/neoforge-1.21.11` and `run/fabric-1.21.11`. For a new dedicated-server world, set `level-type=terraforged:normal` in `server.properties`; in the client, select the TerraForged world preset. Accept Minecraft's EULA before starting a server.

## Manual checks

Critical regression checks are separate from the build pipeline:

```sh
bash checks/storage/run.sh
bash checks/files/run.sh
FASTUTIL_JAR=/path/to/minecraft/fastutil.jar bash checks/libraries/run.sh
FASTUTIL_JAR=/path/to/minecraft/fastutil.jar bash checks/generations/run.sh
bash checks/river/run.sh
```

These checks cover pool/cache ownership and binary datapack export. Storage checks use explicit stand-ins for external dependencies and do not validate Minecraft integration. Legacy visual and exploratory tests are excluded from normal builds.

See [target research](docs/research.md) for the version and loader decision and its evidence limitations, and [compatibility review](docs/compatibility.md) for findings and the manual mod matrix. See the [manual performance guide](docs/performance.md) for profiling and saved-world inspection tools. Extended modpack coverage and client/server behavior still require broader validation.

River-generation alternatives and bounded infinite-world planning are discussed in [the river design review](docs/river-design.md).
