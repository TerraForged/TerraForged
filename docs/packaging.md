# Packaging

`bash gradlew build` writes `build/libs/TerraForged-<minecraft>-<version>.jar`, which runs on Fabric and on NeoForge. The jar is a wrapper with no classes of its own. It carries the jar built for each loader, and each loader unpacks its own:

| Loader | Reads in the wrapper | Loads |
| --- | --- | --- |
| Fabric | `fabric.mod.json`, `jars` | `META-INF/jars/TerraForged-fabric-….jar` |
| NeoForge | `META-INF/jarjar/metadata.json` | `META-INF/jarjar/TerraForged-neoforge-….jar` |

The two builds can't be merged class by class. They hold the same class names, but the Fabric build is remapped to intermediary names and the NeoForge build uses Mojang's. The cost of nesting is size: about 3 MB in place of 1.5 MB.

- Fabric lists the wrapper as `terraforged-bundle`, the parent of `terraforged`. Its metadata asks ModMenu to show it under TerraForged as a library.
- NeoForge has no entry for the wrapper in its mod list. `FMLModType: GAMELIBRARY` in the manifest is what makes it look inside.
- The wrapper repeats the dependencies from `Fabric/src/main/resources/fabric.mod.json`, so a missing Fabric API is reported.
- The wrapper has no `neoforge.mods.toml`, so a mod site may detect only Fabric. Choose both loaders by hand when uploading.

`buildFabric` and `buildNeoForge` still write a single loader's jar to `build/libs`. The build is in `gradle/bundle.gradle`.
