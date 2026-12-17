# Watershed generation

The `watershed_v1` generator plans complete bounded landmasses before sampling chunks. It is retained for explicitly saved V1 worlds. New normal-preset worlds use [continuous V2 generation](continental-generation.md). A saved generator without a `continent` field retains `legacy` generation; the version is serialized with the generator.

## World model

Each integer macro cell contributes a deterministically jittered anchor, with displacement bounded to 0.35 times the cell spacing on each axis. Seven overlapping elongated regions follow a seeded curved spine. Their support is fitted analytically inside the anchor's ownership region and a bounded planning rectangle before coastline noise is evaluated. Two-scale simplex erosion removes land to form bays and coastline detail; it cannot expand land into the safety margin. Rectangle radii vary from 0.65 to 0.9 times spacing. Ellipse support retains at least 0.075 times spacing of ownership clearance. The seabed blend finishes at 0.065 times spacing, outside positive land, so it no longer clips coastlines into ownership polygons. Adjacent plans need neither negotiation nor shared mutable state. This intentionally models separated continents and islands, not arbitrarily connected supercontinents.

Nearest-anchor queries scan a fixed five-by-five neighborhood. The local anchor is at most `sqrt(2) * 0.85` spacings away; excluded candidates are at least 2.15 spacings away on one axis. Construction examines a seven-by-seven neighborhood of anchors. Excluded bisectors remain farther than the ownership fade region throughout the plan rectangle. The constant seabed strip is wider than the maximum interpolation-cell diagonal, keeping the sampled boundary constant too.

Each plan samples a 129 by 129 primitive elevation grid. The outer margin fades to a constant seabed. A boundary-connected ocean search distinguishes real ocean outlets from enclosed depressions. A stable priority flood routes every interior sample to the ocean, recording receivers and depression spill elevations. Reverse traversal accumulates contributing sample area. Rainfall is currently uniform: accumulation represents drainage area within this finite plan, not a climate-driven discharge simulation.

Priority-flood receivers refer to previously removed queue entries. This gives an acyclic graph even on flats. Queue ties use sample index; plans depend only on seed, domain coordinates and the fixed generator implementation. No chunk status, neighboring cache entry, clock or request order participates in routing.

## Runtime budget

The retained plan uses primitive arrays for original elevation, filled elevation, receiver, contributing area, channel tangents and width. Each of the seven retained arrays contains 16,641 entries, totaling 465,948 bytes of payload per plan, or 7,455,168 bytes across 16 cache entries, before object overhead. Temporary construction arrays and the FastUtil integer heap are bounded by the same grid size. The cache retains at most 16 plans in two generations; active callers may retain additional immutable plans.

Cache keys include the complete seed and packed domain coordinates. A future is published while holding the cache lock; expensive construction occurs outside that lock. Resident concurrent requests share the result. Eviction can cause duplicate reconstruction but cannot change output or invalidate a plan already held by a caller. Cache hits allocate no lookup keys.

## Sampling and current limits

The adapter samples terrain in the existing scaled noise-coordinate space. A pair of bounded one-dimensional shears deforms this space before both ownership and terrain/drainage queries: `u = x + f(z)`, `v = z + g(u)`. Their inverse is explicit, so this deformation cannot fold or disconnect a watershed. Cubic value-noise interpolation bounds each derivative by `3 * 0.22 / 1.3`, giving a maximum combined linear stretch below 1.66. Channel widths are defined in planner space and can stretch accordingly. Macro spacing is 8,192 of those units, so automatic horizontal scaling changes its size in world blocks. Published grid elevations are relative to a reference sea level of 63 and translated to the configured sea level. Existing terrain detail and erosion remain in the pipeline; the watershed carver applies after erosion during chunk generation.

River connections follow grid receivers, with cubic Hermite curves using shared node tangents derived from the dominant tributary and downstream connection. Distance evaluation uses eight fixed subdivisions and an expanded bounding-box rejection. Their width grows with the square root of contributing area, with a fixed maximum. Sampling visits only a five-by-five neighborhood of possible segment origins; the omitted origins remain at least 23/27 of a grid step away after accounting for their downstream endpoint and maximum curve displacement, greater than the maximum 42-unit valley radius. Segment profiles combine through minima rather than last-writer selection. A thread-local last-domain lookup avoids acquiring the plan-cache monitor on each column.

Lakes use exact flooded-corner spill elevations above interpolated original ground, rather than interpolated water levels from surrounding hills. If multiple spill levels influence one coarse cell, the lowest eligible spill wins. This is a coarse shoreline approximation, not an explicit basin-polygon reconstruction. The grid still limits small streams and channel direction choices even though rendering smooths their joins. Meanders, climate-driven rainfall, sediment transport and deltas are not modeled in this implementation.

The float coordinates in the existing sampling interface still limit precision far from the origin. The planner itself uses double-precision domain positions and local noise inputs.

## Validation

The manual checks under `checks/watershed` and `checks/watershed-cache` are separate from the normal build. They cover drainage topology, accumulation, margins, seed and request-order independence, reconstruction under cache pressure, concurrency, and diagnostic rendering. Visual output and runtime measurements must be assessed alongside these invariants; a correct drainage graph alone does not establish convincing terrain.


The final atlas uses the actual `NoiseGenerator` with default terrain assets and explicit non-auto-scaled levels, including terrain blending and watershed carving. It excludes erosion and Minecraft decoration. Visual review rejected the initial evenly spaced island layout, then introduced jittered ownership, variable domain radii, coastline perturbation, shared channel tangents and invertible shear. The resulting world still has deliberately separated landmasses and some coarse directional structure; this is a working watershed foundation, not a finished geomorphology model.

Manual validation covers 75 plans across three seeds, totaling 1,248,075 nodes, including graph, flow, ocean connectivity and boundary checks. Lake sampling checks preserve spill elevations under different incoming terrain heights. Sampler request-order, cache-pressure, concurrent-use and shear round-trip checks complement the graph tests. All remain outside Gradle's normal build tasks.

The revised silhouette atlas covers seeds `846731092`, `-17359241` and `0` at normal preset horizontal scaling. Each has a continent overview, a 2,500-block watershed view and a 512-block actual confluence close-up, with coordinates, scale bars and a zoom marker. These renders still exclude erosion and decoration. The shape revision changes only plan construction; retained arrays, cache capacity and hot sampling are unchanged.
