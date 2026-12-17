# River generation design options

The current default uses [continuous continents and shared drainage](continental-generation.md). Earlier bounded-landmass experiments below are retained as design history and saved-world compatibility.

The bounded landmass watershed implementation is described in [watershed generation](watershed-generation.md). The review below records the legacy algorithm and the broader design tradeoffs.

This review includes narrow routing and seed-cache fixes, followed by proposals for a future redesign. It does not implement catchment hydrology. It concerns the active mod implementation, reached by [`ContinentNoise.sample`](../src/main/java/com/terraforged/mod/worldgen/noise/continent/ContinentNoise.java#L98), rather than the older Engine river classes.

## Current behavior and limits

[`RiverGenerator.computeNodes`](../src/main/java/com/terraforged/mod/worldgen/noise/continent/river/RiverGenerator.java#L149) connects continent cells to their lowest cardinal neighbor using continent base noise. It discovers incoming neighbors locally, creates displaced half-edge segments, extends ocean connections, and optionally places a short lake segment near a source. This is inexpensive local procedural drainage, not catchment simulation. Local minima can terminate inland without an explicit basin/outlet model. Width is derived from local noise by `getRadius`, not accumulated upstream flow, so a confluence does not inherently increase discharge or width. Heights likewise follow cell noise rather than a solved channel elevation profile.

[`sample`](../src/main/java/com/terraforged/mod/worldgen/noise/continent/river/RiverGenerator.java#L82) scans a fixed 3-by-3 cell neighborhood and selects only the nearest river and lake segment. That keeps work bounded, but does not explicitly merge overlapping tributary profiles. The neighborhood needs a geometric coverage proof if warp strength or valley width increases. [`RiverNode`](../src/main/java/com/terraforged/mod/worldgen/noise/continent/river/RiverNode.java#L32) projects onto the straight chord before applying lateral displacement, so the resulting distance is an approximation to distance from the curved channel. [`RiverCarver`](../src/main/java/com/terraforged/mod/worldgen/noise/continent/river/RiverCarver.java#L62) applies valley, bank, bed, and erosion profiles; those useful visual controls can survive a topology redesign.

## Correctness fixes

Outgoing and incoming connections now use one downstream selector. Previously outgoing selection chose the last equally low neighbor, while incoming selection chose the first; controlled production-generator fixtures reproduce mismatched half-segments. The shared rule preserves existing strictly downhill tie choices. Equal-height plateau edges descend lexicographically by cell coordinate, preventing plateau cycles while allowing explicit local sinks. These repairs can change newly generated terrain at affected connections; they do not rewrite existing chunks.

The continent world-offset cache now keys its single immutable entry by seed. Previously the first seed sampled on a shared generator supplied the offset for later seeds. Same-seed reads remain lock-free, misses synchronize and atomically publish the seed/value pair, and the original spawn-offset calculation is unchanged. The separate asymmetric spawn-neighborhood predicate remains unchanged because altering it could shift the entire continent layout.

Manual checks live in `checks/river-topology` and `checks/world-offset`, outside the build pipeline. They exercise actual production classes, including routing fixtures, traversal order, cache pressure, and shared-generator seed changes. They do not establish visual confluence quality or exact global hydrology.

The current 1,024-entry cache and thread-local sample already avoid unlimited retained networks and per-sample scratch allocation. Cache misses allocate `RiverPieces`, segment records, and arrays; [`RiverPieces.ensureCapacity`](../src/main/java/com/terraforged/mod/worldgen/noise/continent/river/RiverPieces.java#L71) grows arrays one element at a time. Reduce construction churn if profiling shows misses matter; do not replace bounded local work with recursive upstream traversal.

## Alternatives

| Approach | Benefit | Cost or limitation |
| --- | --- | --- |
| Improve the existing cell graph | Lowest implementation risk; canonical edge ownership, consistent plateau routing, smoother confluences and channel-distance evaluation | Still lacks globally consistent catchment discharge and realistic basin drainage |
| Bounded regional drainage with shared boundary contracts | Explicit lakes/spillways, terrain-aware tributaries, coherent channel widths inside a region | Requires deterministic inlet/outlet planning above the region; independent finite halos alone cannot guarantee globally consistent drainage |
| Hierarchical drainage skeleton followed by terrain synthesis | River connectivity and downstream elevation become design constraints; large valleys and tributaries align naturally | Largest worldgen change; can impose visible regional structure unless the hierarchy and local refinement are carefully varied |

Recommend the first approach as an incremental improvement, then prototype bounded regional drainage on a hierarchical skeleton. Avoid whole-world hydraulic erosion or recursively computing every upstream cell: neither has a useful fixed worst-case budget for arbitrary infinite-world chunk requests.

## Proposed stages and boundary contract

1. Keep the existing algorithm as a saved generator version. Introduce a separately selected version for topology changes. First unify routing and edge identity; explicitly distinguish a terminal lake basin from an accidental minimum. Use integer cell coordinates and a stable hash as the final tie-breaker. Measure confluences and mouths before widening the feature set.
2. Prototype a fixed-size planning tile, for example 64-by-64 coarse samples, with a fixed halo. A higher-level deterministic plan assigns its boundary crossings. Each shared edge has one canonical owner and an immutable contract: crossing positions, flow direction, bed/water elevations, tangent, width/discharge class, lake spill status, and influence bounds. Both adjacent tiles derive exactly the same contract from world seed, generator version, configuration identity, and canonical coordinates. Chunk generation must never negotiate with already-generated neighbors.
3. Route the tile interior between these constraints using a bounded priority-flood or least-cost solve over a primitive grid. Enforce non-increasing downstream water-surface elevation as well as bed elevation, preserve positive water depth, and explicitly represent waterfalls and closed basins. Connected lakes need a common water surface and an assigned spill elevation; independently clamping each channel bed is insufficient. Form confluence profiles from the shared channel graph instead of picking only one nearest segment. Refine channels with bounded curves and carve terrain around their prescribed elevations.

The hierarchy must itself terminate in a fixed number of levels and have a defined closed-basin/ocean fallback; naming a hierarchy does not solve infinite upstream dependencies. For an initial prototype, use a fixed maximum catchment extent and derive boundary discharge classes from the coarser plan. Treat them as procedural controls, not exact global mass conservation. Exact contributing area across an unbounded catchment cannot be obtained with a constant local sampling budget. Local flow accumulation can then distribute the assigned budget inside each bounded region.

Halo size must cover maximum channel displacement plus valley influence, not an arbitrary number of neighboring tiles. Cross-boundary interpolation must share endpoints, elevations and tangents. Interior geometry must not introduce additional boundary crossings outside the contract. Use quantized global coordinates for identities and local float coordinates for geometry to limit far-coordinate precision loss.

## Runtime and validation budget

Build immutable planning tiles off the per-column sampling path. Bound tile dimensions, solver iterations, segments per tile, halo width, hierarchy depth, simultaneous builds, and retained bytes. Cache identity must include seed and generator/configuration version; eviction or task order must never affect results. Avoid recursive cache loading and waiting on neighboring planning tasks. Coalesce duplicate tile requests only if the implementation cannot create dependency cycles.

Use reusable primitive arrays for elevations, queue indices, parents and flow totals. Publish compact segment arrays once; avoid per-point vectors, boxed maps and streams. Minecraft's existing FastUtil primitive collections are suitable where a dense array is not appropriate. Limit thread-local scratch to known worker counts, and account for retained scratch separately from the tile cache. Prefer measured byte budgets over an entry count when tile sizes vary. Keep squared-distance rejection and spatial bins for hot sampling; only refine distance for nearby candidates.

Only critical invariants belong in fast automated tests: identical shared-edge contracts, acyclic routing/explicit sinks, monotone channel profiles, and identical outputs across request order/cache eviction. Keep terrain atlases, multi-seed exploration, full-world comparisons and allocation/throughput profiles manual. Compare cold misses, cache churn and steady-state sampling, including peak retained memory and allocation rate, before choosing the regional planner over the improved local graph.

## Best next step after routing correctness

Prioritize **confluence continuity**, not larger catchment simulation. `RiverGenerator.sampleNode` chooses the nearest centerline by raw squared distance, then `recordNode` adopts that single segment's height and width. At the bisector between two tributaries the winning profile can change abruptly; a farther but wider channel can also be ignored. This is a concrete local limitation that can be investigated without changing drainage topology or adding unbounded dependencies.

First produce a manual diagnostic atlas from the active sampler. Then prototype channel-envelope composition over the already bounded candidate set: evaluate each candidate's bank/bed influence and combine the applicable carved profiles in an order-independent way. Preserve shared junction elevations and positive depth; do not merely average unrelated water surfaces or use distance divided by width as a complete fix. A minimum bed envelope alone can create unnaturally deep junctions, so inspect bed and water profiles together. Keep candidate storage fixed-size or process candidates incrementally, with no per-column allocation. Gate changed worldgen behind the generator version described above.

Second, if the atlas shows uneven width around bends, improve `RiverNode` distance evaluation. The existing straight-chord projection followed by displaced-point distance is not a closest-point solution for the displaced curve. A small fixed subdivision count plus a fixed refinement budget is a practical bounded alternative; precompute segment geometry on cache construction and keep hot-path scratch primitive. Do not use unconstrained iterative minimization. Third, address discharge-based widening only with an explicitly finite upstream horizon or bounded watershed plan, and label finite-horizon flow as approximate. It is a larger behavior change than repairing junction profiles.

### Manual atlas specification

Use a standalone developer runner on the mod runtime classpath, outside `check` and ordinary builds. Instantiate the same settings, seed and context as normal generation and invoke the active terrain/noise pipeline, including `ContinentNoise.sampleRiver`; do not render the Engine legacy graph or reimplement routing in Python. Capture existing `NoiseSample` fields before and after river application, preserving the actual terrain-height input and resetting reusable sample objects between points. Calling the carver with a default zero-height sample would give a misleading picture.

Render a coarse overview, then high-resolution crops around confluences, inland terminations, coasts and cell boundaries. Suggested panels are pre-carve elevation, post-carve elevation, river mask, and terrain classification; add elevation differences and cross-sections through suspicious junctions. A graph overlay may use a diagnostic-only adapter to cached node geometry, but the raster must come from actual sampler output. Record seed, preset, generator version, extent, sample spacing, code revision and elapsed/allocation measurements beside each image. Stream rows or reuse primitive image buffers rather than retaining a `NoiseSample` per pixel.

Repeat the same crop in forward, reverse and fixed shuffled tile order, and after cache churn; compare sampled scalar arrays bit-for-bit separately from image rendering. Sample overlapping neighboring crops to expose border disagreement. Start with a small fixed seed set and bounded image dimensions, then manually expand only when a specific defect needs coverage. The atlas is a review tool and optional stress check, not a new build dependency or proof of physical hydrology.
