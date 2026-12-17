# Continuous continents and drainage

New normal-preset worlds select `watershed_v2`. Existing saved `watershed_v1` and missing-field `legacy` generators retain their previous implementations.

## Shared terrain model

`ContinentalField` defines one global elevation function. Broad continental structure, regional variation and coastline detail contribute at different scales, with smooth coordinate warping. This is a fixed-cost multiscale simplex implementation, not a port of Minecraft's old zoom-layer algorithm. Its hierarchical scale composition follows the same broad-to-fine idea without recursive layer sampling in the column hot path.

The same field determines land/sea classification, coarse relief and the heights used to route drainage. Existing terrain assets add local detail; channel carving constrains that detail around the planned waterways. Coasts and rivers do not use separate continent ownership masks. Land can cross any cache boundary, and cache boundaries never become oceans or outlets.

## Bounded global drainage

Drainage nodes are spaced 96 noise-coordinate units apart. Every land node selects the lowest member of its eight-neighbor neighborhood and itself. Equal heights use global Z then X coordinates. Every nonterminal edge strictly decreases this potential, so the graph cannot cycle. Ocean nodes and genuine local minima terminate.

Flow is a 24-edge upstream estimate: start with one unit of rainfall per land node, then repeatedly add upstream contributions. It is not total catchment discharge, and contributions can leave the horizon downstream. Width interpolation avoids abrupt endpoint changes, but exact mass conservation over arbitrary catchments is not claimed.

Cached tiles contain a 32-by-32 core and three nodes of sampling halo on each side. Construction evaluates a 30-node halo, sufficient for routing, the 24-step recurrence and lake certification. Shared nodes are computed from the same global field and dependencies, so independently constructed overlapping tiles match bit-for-bit. Construction never requests another tile.

The two-generation cache retains at most 64 immutable tiles. A tile publishes 1,444 nodes with height, flow, direction, width and terminal-lake level: 24,548 bytes of primitive-array payload, or 1,571,072 bytes across 64 tiles before headers. Active workers may retain additional plans and bounded construction scratch. Per-column lookup uses a thread-local last tile and allocates no lookup keys.

Curved channels retain shared node tangents, eight fixed distance subdivisions and bounded candidate searches. Endpoint water levels are clamped to sea level before interpolation. No recursive upstream traversal occurs during sampling.

## Conservative terminal lakes

A genuine land sink proposes water four blocks above its ground elevation. A bounded sublevel flood accepts it only when its component is enclosed within eight grid steps and contains no lower canonical root. Searches reaching the radius boundary are rejected; the boundary is never treated as a spill or outlet. Canonical roots prevent competing accepted levels in overlapping components.

Published lake levels take priority over nearby river carving. This certificate applies to the coarse drainage grid, not every saddle in the finer continuous field. These are closed terminal pools, not a general lake-spill solver. Large unresolved depressions remain sinks. No guarantee that every river reaches an ocean is made. The eight-neighbor graph also retains visible direction bias and some angular joins despite curved rendering; finer flow-guided channel refinement remains future work.

## Validation and geography measurements

Manual diagnostics under `checks/continental` remain outside normal builds. They compare shared tile nodes, negative-coordinate boundaries, fresh/reverse/cache-pressure/concurrent results and actual sampler outputs. Lake fixtures exercise enclosed, open and competing-root cases.

Wide maps use the same 100,000-by-100,000-block extent, seeds `846731092`, `-17359241` and `0`, and normal-preset scaling. On a 256-by-256 actual-sampler raster, the previous design contained approximately 23.48%, 24.13% and 22.42% land. Initial V2 samples contained 54.77%, 54.77% and 49.80%. The largest four-connected land components increased from 740/770/706 raster cells to 27,931/22,592/17,078. Inland waterways count as part of land for this metric. Raster resolution can miss narrow connections; these figures describe sampled geography, not an exact pathfinding guarantee.

Sampler atlases include terrain blending and river/lake carving, but exclude erosion, Minecraft structures and decoration. Runtime checks separately exercise actual saved chunks. No full-server generation speedup is claimed from these geographical changes.

Final manual checks passed 75 tiles, 34,200 shared-node comparisons including lake levels, three lake fixtures, 102 actual sampler determinism cases and 563 actual pool-water checks. Both loader builds passed. A manual mixed-terrain sampler benchmark observed zero caller-thread allocation on two warmed 100,000-sample passes; this does not measure full chunk generation or asynchronous worker allocations.
