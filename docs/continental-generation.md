# Continuous continents and drainage

New normal-preset worlds select `watershed_v2`. Existing saved `watershed_v1` and missing-field `legacy` generators retain their previous implementations.

## Shared terrain model

`ContinentalField` defines one global elevation function. Broad continental structure, regional variation and coastline detail contribute at different scales, with smooth coordinate warping. This is a fixed-cost multiscale simplex implementation, not a port of Minecraft's old zoom-layer algorithm. Its hierarchical scale composition follows the same broad-to-fine idea without recursive layer sampling in the column hot path.

The same field determines land/sea classification, coarse relief and the heights used to route drainage. Existing terrain assets add local detail; channel carving constrains that detail around the planned waterways. Coasts and rivers do not use separate continent ownership masks. Land can cross any cache boundary, and cache boundaries never become oceans or outlets.

## Bounded global drainage

Drainage nodes are spaced 96 noise-coordinate units apart. Raw terrain heights remain separate from routing elevations. Thirty-two bounded relaxation passes lower routing elevations by at most 24 blocks, with positive globally reproducible resistance costs: each edge costs `0.05 × distance × (resistanceA + resistanceB)`, with node resistance in [0.5, 1.5]. Among strictly descending neighbors, routing selects the lowest Bellman score (neighbor potential plus edge cost), avoiding uniform diagonal route choices. Equal-potential fallback uses canonical global ordering. Every nonterminal edge strictly decreases this potential, so the graph cannot cycle. Ocean nodes and genuine local minima terminate.

Flow is a 24-edge upstream estimate: start with one unit of rainfall per land node, then repeatedly add upstream contributions. It is not total catchment discharge, and contributions can leave the horizon downstream. Width interpolation avoids abrupt endpoint changes, but exact mass conservation over arbitrary catchments is not claimed.

Cached tiles contain a 32-by-32 core and three nodes of sampling halo on each side. Construction evaluates a 62-node halo, sufficient for routing, the 24-step recurrence and lake certification. Shared nodes are computed from the same global field and dependencies, so independently constructed overlapping tiles match bit-for-bit. Construction never requests another tile.

The two-generation cache retains at most 64 immutable tiles. Published arrays retain approximately 3.8 MB of primitive payload across 64 tiles before headers; bounded construction uses approximately 0.71 MB of primitive scratch per tile. Active workers may retain additional plans and bounded construction scratch. Per-column lookup uses a thread-local last tile and allocates no lookup keys.

Curved channels use shared jittered nodes, flow-aligned tangents clamped to 0.8 node spacing, bounded meanders and distance subdivisions. Candidate coverage includes `STEP × (6.4 / 27)`, approximately 22.76 noise units, for tangent overshoot. Ocean endpoints retain their shore positions. Selected steep reaches concentrate their descent into a short drop; this geometry alone does not establish a continuous falling-water sheet. Endpoint water levels are clamped to sea level before interpolation. No recursive upstream traversal occurs during sampling.

## Conservative terminal lakes

A genuine land sink proposes water four blocks above its routing potential. A bounded sublevel flood accepts it only when its component is enclosed within eight grid steps and contains no lower canonical root. Searches reaching the radius boundary are rejected; the boundary is never treated as a spill or outlet. Canonical roots prevent competing accepted levels in overlapping components.

Published lake levels take priority over nearby river carving. This certificate applies to the coarse drainage grid, not every saddle in the finer continuous field. These are closed terminal pools, not a general lake-spill solver. Large unresolved depressions remain sinks. No guarantee that every river reaches an ocean is made. The underlying eight-neighbor graph and finite routing horizon remain limitations despite curved rendering and improved outlet routing.

## Validation and geography measurements

Manual diagnostics under `checks/continental` remain outside normal builds. They compare shared tile nodes, negative-coordinate boundaries, fresh/reverse/cache-pressure/concurrent results and actual sampler outputs. Lake fixtures exercise enclosed, open and competing-root cases.

Wide maps use the same 100,000-by-100,000-block extent, seeds `846731092`, `-17359241` and `0`, and normal-preset scaling. On a 256-by-256 actual-sampler raster, the previous design contained approximately 23.48%, 24.13% and 22.42% land. Initial V2 samples contained 54.77%, 54.77% and 49.80%. The largest four-connected land components increased from 740/770/706 raster cells to 27,931/22,592/17,078. Inland waterways count as part of land for this metric. Raster resolution can miss narrow connections; these figures describe sampled geography, not an exact pathfinding guarantee.

Sampler atlases include terrain blending and river/lake carving, but exclude erosion, Minecraft structures and decoration. Runtime checks separately exercise actual saved chunks. No full-server generation speedup is claimed from these geographical changes.

The earlier V2 baseline manual checks passed 75 tiles, 34,200 shared-node comparisons including lake levels, three lake fixtures, 102 actual sampler determinism cases and 563 actual pool-water checks. Both loader builds passed. A manual mixed-terrain sampler benchmark observed zero caller-thread allocation on two warmed 100,000-sample passes; this does not measure full chunk generation or asynchronous worker allocations.

## Planning cost

The final routing increases bounded cold planning work: the isolated diagnostic observed 139.361 ms and 3,090,120 bytes allocated for a cold 1,024-sample sweep across multiple plans, versus 20.466 ms and approximately 680 KB previously. These allocation totals include objects beyond primitive scratch. Warmed passes measured approximately 207/190/185 ms with 624/0/0 caller-thread allocated bytes. The changed terrain mix prevents a direct speedup claim. This does not measure full-server generation or asynchronous worker allocations.

Final weighted-routing diagnostics passed 75 tiles, 34,200 overlapping nodes, 102 sampler cases, 70 transition edges and 11,528 active diagonal edges. Sampled ocean termination changed from 12/28, 8/32 and 6/24 origins to 30/31, 42/45 and 26/30 across the three seeds. Active origin membership changes with flow despite a fixed sampling grid. Longest traced ocean routes were approximately 13.64, 14.12 and 9.10 km. These bounded samples do not establish universal ocean access.
