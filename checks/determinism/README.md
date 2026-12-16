# Manual cave determinism checks

These diagnostics are excluded from Gradle and distribution jars. Run only against a disposable NeoForge 1.21.1 server using JDK 21. The agent deliberately evicts cave metadata, clears terrain caches and temporarily zeroes chunk heightmaps before restoring them.

Build:

```sh
JAVA_HOME=/path/to/jdk21 bash checks/determinism/build.sh
```

With the packaged server running, replace PID and output directory:

```sh
$JAVA_HOME/bin/java -cp build/manual-determinism Attach PID "$PWD/build/manual-determinism/agent.jar" '/absolute/output/forward|2051,2056;2051,2057;2063,2056;-65,-270'
```

Request the same chunks after a clean save and process restart into a second output directory. Then use a fresh world with the identical seed/preset and request the same set in reverse order into a third directory. Disable random ticks and mob spawning; do not request these chunks at FULL status beforehand.

```sh
python checks/determinism/compare.py /absolute/output/forward /absolute/output/reload /absolute/output/reverse
```

Every requested chunk is sampled at CARVERS status. Reports include SHA-256 hashes of all block states and quart biomes, plus ordered cave metadata by cave-config index. Checks require unchanged snapshots after reconstruction, identical retained metadata after forced cache rotation, identical reconstruction with perturbed heightmaps, and equal stage output across request orders and reload. Warm metadata may be absent after a restart or earlier eviction; cold reconstruction is always compared. This diagnostic does not establish final feature placement or tick-state equivalence.

Append `|FEATURES` to the agent argument to generate the entire requested set through FEATURES before taking any snapshot. This prevents later requests from invalidating earlier snapshots through neighboring feature writes. Use `compare.py --allow-cold` for this mode because decoration consumes cave metadata.

Append `|FEATURES|SNAPSHOT` for a vanilla-generator control. This records only stage hashes and explicitly marks cache checks as not tested; it does not access TerraForged internals. Use exactly the same coordinate set and seed for forward/reverse controls. Disable the watchdog only in the disposable fixture (`max-tick-time=-1`) while running the blocking diagnostic, then restore its prior value. Hashing, reflection and cache perturbations are diagnostics and must never be included in performance measurements.


The validated fixture uses seed `846731092`, preset `terraforged:normal`, NeoForge `21.1.268`, JDK 21, a 2 GB heap and two active processors. The example coordinates include nonempty GLOBAL and UNIQUE cave metadata and a plains-village start at `-65,-270`. Changing the seed requires choosing nonempty cave targets again; an all-empty metadata run fails deliberately.

For an end-to-end cache comparison, append `|FEATURES|WARM` or `|FEATURES|COLD` and use separate fresh worlds with identical seed, preset and request order. Both modes first generate every target through CARVERS and assert every target retains cave metadata, including at least one nonempty list. COLD then clears both cave and terrain caches before requesting FEATURES. WARM leaves them intact. `cache-mode.json` records actual coverage and cache size before FEATURES; final hashes are collected only after all target FEATURES requests finish. Compare these output directories with `compare.py --allow-cold`.

Opposite request order can change overlapping vanilla placed-feature blocks even with a fixed seed. The vanilla snapshot-only control distinguishes this behavior from TerraForged cave planning. Do not treat opposite-order FEATURES equality as a universal Minecraft invariant or interpret snapshot-only reports as cache validation.
