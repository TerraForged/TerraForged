# Owned libraries

Sources are maintained in this repository and built without external TerraForged Maven artifacts. Original licenses are retained in each module.

| Module | Source repository | Revision |
| --- | --- | --- |
| Engine | https://github.com/TerraForged/Engine | `ff665ac1dc3f12c7db48324177a3abb80ca9ac61` |
| Noise2D | https://github.com/TerraForged/Noise2D | `a3c7f2d9e229b54b15783f8a202eb792ea942d39` |
| Cereal | https://github.com/TerraForged/Cereal | `aaa1b461d30e3b6b0e6c1b205b8f86bedc4c8f9f` |

Engine uses upstream `0.2.x`, whose build declares version `0.3.0` and provides the engine namespace required by TerraForged. Upstream master uses an incompatible namespace.

Legacy Noise2D serialization checks remain available with `./gradlew :Noise2D:manualTest`; they are not attached to the normal build or check tasks.
