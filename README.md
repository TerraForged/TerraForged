# TerraForged

TerraForged is a terrain generation mod for Minecraft Java Edition. This branch targets Minecraft **1.21.1** on **NeoForge** and **Fabric**. Both loader builds, dedicated-server generation, save/reload and Sodium client rendering have passed the scoped checks. See the [validation record](docs/validation.md) before using it in an existing world.

The repository contains the mod and its owned Engine, Noise2D and Cereal libraries. Library sources build locally; their origins and licenses are recorded in [libraries/README.md](libraries/README.md).

## Build and run

Use JDK 21 and the checked-in Gradle wrapper. The first build downloads Minecraft, mappings and loader tooling.

| Task | Command |
| --- | --- |
| NeoForge build | `bash gradlew build` |
| Fabric build | `bash gradlew -p Fabric build` |
| Both loaders | `bash gradlew buildAll` |
| Manual NeoForge data generation | `bash gradlew runData -PdataOutput=/absolute/output/path` |
| NeoForge client | `bash gradlew runClient` |
| NeoForge server | `bash gradlew runServer` |
| Fabric client | `bash gradlew -p Fabric runClient` |
| Fabric server | `bash gradlew -p Fabric runServer` |

NeoForge artifacts are written to `build/libs`; Fabric artifacts are written to `Fabric/build/libs`. Install the artifact matching your loader. Fabric also requires Fabric API (validated with 0.116.19+1.21.1). Development runs use `run/neoforge-1.21.1` and `Fabric/run/1.21.1`. For a new dedicated-server world, set `level-type=terraforged:normal` in `server.properties`; in the client, select the TerraForged world preset. Accept Minecraft's EULA before starting a server.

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
