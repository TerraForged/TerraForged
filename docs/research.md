# Minecraft and loader target research

Research date: 16 December 2026. Target: **Minecraft 1.20.1, Forge and Fabric**.

## Evidence and limitations

The public Modrinth search API reports the largest mod and modpack catalog among the compared modern releases for 1.20.1. This is an ecosystem breadth proxy, not a measurement of active players. No authoritative cross-launcher player census was available. Search loader and game-version facets apply to projects: a project supporting different loaders on different releases can inflate a loader/version intersection. Counts overlap and must not be summed. Lifetime project downloads cannot establish downloads for an individual Minecraft release.

[Mojang's manifest](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json) reported release **26.4**, with snapshot **26.4.1-rc-3**. The latest release and best-supported modding target are different decisions.

[TerraForged's branch list](https://api.github.com/repos/TerraForged/TerraForged/branches?per_page=100) has development lines through `0.3.x`. Its [Gradle properties](https://github.com/TerraForged/TerraForged/blob/0.3.x/gradle.properties) specify Forge `41.0.22`, corresponding to Minecraft 1.19. Minecraft 1.20.1 therefore exceeds the repository's latest supported game version. The latest published mod file could not be independently verified: CurseForge's files page returned HTTP 403, and the Modrinth `terraforged` project lookup returned 404. Do not confuse the verified development target with a verified latest stable publication.

## Version comparison

Live Modrinth project counts, using `project_type:mod` and the indicated `versions` facet:

| Minecraft | Mod projects |
| --- | ---: |
| 1.19 | 6,290 |
| 1.19.1 | 5,861 |
| 1.19.2 | 12,632 |
| 1.19.3 | 7,134 |
| 1.19.4 | 9,372 |
| 1.20 | 0 |
| 1.20.1 | 36,070 |
| 1.20.2 | 12,234 |
| 1.20.3 | 10,268 |
| 1.20.4 | 14,112 |
| 1.20.5 | 9,172 |
| 1.20.6 | 11,362 |
| 1.21 | 16,040 |
| 1.21.1 | 34,597 |
| 1.21.2 | 12,426 |
| 1.21.3 | 13,622 |
| 1.21.4 | 18,435 |
| 1.21.5 | 15,746 |
| 1.21.6 | 14,106 |
| 1.21.7 | 14,177 |
| 1.21.8 | 18,204 |
| 1.21.9 | 13,915 |
| 1.21.10 | 16,123 |
| 1.21.11 | 21,054 |
| 26.1 | 13,106 |
| 26.2 | 16,096 |
| 26.3 | 12,896 |
| 26.4 | 5,132 |

The literal `1.20` query returned zero; this is a search result, not proof that no mods were released for that version. Modpack project counts provide a second breadth measure: 1.20.1 has 7,412, 1.21.1 has 5,374, and 26.4 has 157. This comparison samples the strongest mod candidates and the latest release rather than exhaustively ranking every pack version.

Sorting matching packs by downloads found Fabulously Optimized, Zombie Invade 100 Days, Cobblemon Official Modpack [Fabric], Better MC [FABRIC] - BMC2, and Sodium Plus in the top five for 1.20.1. For 1.21.1 the top five were Fabulously Optimized, Cobblemon Official Modpack [Fabric], COBBLEVERSE, Vanilla Perfected, and The Pixelmon Modpack. These results verify listed version coverage; their cumulative download totals span versions and are not used to claim player share.

## Loader comparison

| Loader | 1.20.1 matching mod projects | 26.4 matching mod projects |
| --- | ---: | ---: |
| Forge | 26,401 | 1,634 |
| Fabric | 18,579 | 4,944 |
| NeoForge | 5,432 | 2,981 |
| Quilt | 5,179 | 1,697 |

Choose Forge and Fabric for 1.20.1. They lead this catalog proxy by a substantial margin. A third loader would add maintenance and verification costs without comparable catalog reach. For latest-release work, Fabric and NeoForge lead; Quilt is third by project tags, but that does not independently establish working 26.4 loader support.

Actual loader metadata checks:

- [Fabric game metadata](https://meta.fabricmc.net/v2/versions/game) lists 26.4 as stable.
- [Fabric 1.20.1 loader metadata](https://meta.fabricmc.net/v2/versions/loader/1.20.1) returned loader 0.20.1 as the first result. This verifies availability, not the build's chosen pin.
- [NeoForge Maven metadata](https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml) includes 26.4 builds through `26.4.0.34-beta`, updated 15 December 2026. Latest-game NeoForge support is still labeled beta.
- Forge promotion and Maven metadata endpoints returned HTTP 403 during this research. Build dependency resolution must separately verify the selected Forge pin.

## Reproducing the catalog queries

Use the [Modrinth search API](https://docs.modrinth.com/api/operations/searchprojects/):

```python
import json
import urllib.parse
import urllib.request

facets = [["project_type:mod"], ["versions:1.20.1"], ["categories:forge"]]
query = urllib.parse.urlencode({"facets": json.dumps(facets), "limit": 0})
url = "https://api.modrinth.com/v2/search?" + query
with urllib.request.urlopen(url) as response:
    print(json.load(response)["total_hits"])
```

Omit the categories facet for overall version counts. Substitute each version and loader for the comparison table. Replace `project_type:mod` with `project_type:modpack` for pack counts. Use `limit=5` and `index=downloads` for the cited popular-pack coverage sample. Counts are live and will change.
