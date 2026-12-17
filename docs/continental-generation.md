# Continuous continents and drainage

New normal-preset worlds select `watershed_v2`. Existing saved `watershed_v1` and missing-field `legacy` generators retain their previous implementations.

## Shared terrain model

`ContinentalField` defines one global elevation function. Broad continental structure, regional variation and coastline detail contribute at different scales, with smooth coordinate warping. This is a fixed-cost multiscale simplex implementation, not a port of Minecraft's old zoom-layer algorithm. Its hierarchical scale composition follows the same broad-to-fine idea without recursive layer sampling in the column hot path.

The same field determines land/sea classification, coarse relief and the heights used to route drainage. Existing terrain assets add local detail; channel carving constrains that detail around the planned waterways. Coasts and rivers do not use separate continent ownership masks. Land can cross any cache boundary, and cache boundaries never become oceans or outlets.

## Spill-solved drainage

Drainage nodes are spaced 96 noise-coordinate units apart. Each node receives a water level and a tie-breaking order, compared lexicographically. The pair is solved by repeated local minimisation: a node takes the lowest candidate offered by its neighbours, but never drops below its own floor, which is the raw terrain height less a bounded incision of at most 20 blocks and at most half the local relief. Any starting state in which every land node has a strictly lower neighbour keeps that property under this update, so after the solve every reached land node has a strictly lower neighbour and following those links always ends at sea-level water or at a pinned inland sea. Nodes are never left as unplanned sinks; the hydrology check counts them and requires zero.

The solve runs on two lattices. A coarse lattice of every fourth node, four-connected, runs 64 passes and reaches roughly 53 km, which is what carries a spill path out of a large depression. The fine lattice, eight-connected, is seeded from the coarse result by exact integer interpolation and refined for 16 passes. Levels are fixed-point integers, so overlapping tiles built independently agree bit for bit. Routing among strictly lower neighbours prefers the lowest ground, with a small resistance term for variety, and a diagonal is only taken toward the lowest corner of its cell so channels cannot cross.

Where the solved water level sits above the terrain, the depression is a basin. A basin whose flood stays within eight nodes at one exact level, and whose canonical root is selected by hash, becomes a lake at that level. Other basins are filled: ground lying below the basin surface interpolated between nodes is raised to it and flattened into a plain, so the shore follows the terrain contour rather than the node grid. Lowland filled floors are wetland, described below. Lakes and filled basins both spill through their lowest outlet, so rivers continue downstream of them.

Rare inland seas are coarse terminal nodes: the lowest land within five coarse steps, with no ocean inside the search radius, a rim at least ten blocks above, and a one-in-four hash. They are the only places a river may end other than the ocean.

Flow is an upstream count over a 40-edge horizon combined with chain depth, capped at 800, and never decreases downstream. A node is a river from flow 14. Channel half-width is `(1.2 + 5.8 × sqrt(flow / 800)) × (1 + 0.5 × lowland)` noise units and never decreases downstream. It is not total catchment discharge.

Cached tiles contain a 32-by-32 core and three nodes of sampling halo on each side. Construction evaluates a 61-node border around that. Elevation samples are cached in shared blocks so neighbouring tiles reuse them. Construction never requests another tile. The two-generation cache retains at most 64 immutable tiles, and per-column lookup uses a thread-local last tile and allocates nothing.

## Channels, falls and valleys

Curved channels use shared jittered nodes and flow-aligned tangents clamped to 0.8 node spacing. Only the largest tributary at a junction arrives tangentially and widens into its parent; smaller ones keep their own width. The water surface along an edge is level near both ends, over a distance scaled to channel width, so every channel meeting at a node shares that node's level. Drops of 12 blocks or more concentrate most of their descent into a short fall. The bed is cut deep enough below the surface, in proportion to the gradient, that neighbouring water columns always share a face.

Beside the channel the terrain is capped by a valley profile: a floodplain beside wide, gentle reaches, and walls that steepen into a canyon where the channel is cut more than eight blocks below the surrounding ground. A low bank keeps water enclosed where the ground would otherwise be lower. A channel affects columns within 50 noise units. No recursive upstream traversal occurs during sampling.

## Wetlands

Filled basin floors with a water table at or below 100 blocks are wetland. The ground blends toward the water table over the first three blocks of basin depth, keeping a share of the terrain relief, with low hummocks and broad dry rises up to six blocks high. Where the four surrounding nodes share one level a smooth noise opens shallow pools at exactly that level, thinning toward the edge of the level floor and absent inside river valleys. Wetland columns carry the wetland terrain type; pools are water columns. The biome sampler maps wetland to swamp in temperate climates and mangrove swamp in tropical ones, leaving other climates unchanged. Classification depends only on the plan and position, so biomes and terrain agree.

## Precision

`ContinentalField` and the river sampler work in double precision, and world columns pass exact coordinates to both. Near the origin the field matches the earlier float implementation to within 0.001 blocks. Terrain detail noise from the existing terrain assets remains single precision.

## Validation and geography measurements

Manual diagnostics under `checks/continental` remain outside normal builds. They compare shared tile nodes, negative-coordinate boundaries, fresh/reverse/cache-pressure/concurrent results and actual sampler outputs. Lake fixtures exercise enclosed, open and competing-root cases.

Wide maps use the same 100,000-by-100,000-block extent, seeds `846731092`, `-17359241` and `0`, and normal-preset scaling. On a 256-by-256 actual-sampler raster, the previous design contained approximately 23.48%, 24.13% and 22.42% land. Initial V2 samples contained 54.77%, 54.77% and 49.80%. The largest four-connected land components increased from 740/770/706 raster cells to 27,931/22,592/17,078. Inland waterways count as part of land for this metric. Raster resolution can miss narrow connections; these figures describe sampled geography, not an exact pathfinding guarantee.

Sampler atlases include terrain blending and river/lake carving, but exclude erosion, Minecraft structures and decoration. Runtime checks separately exercise actual saved chunks. No full-server generation speedup is claimed from these geographical changes.

The earlier V2 baseline manual checks passed 75 tiles, 34,200 shared-node comparisons including lake levels, three lake fixtures, 102 actual sampler determinism cases and 563 actual pool-water checks. Both loader builds passed. A manual mixed-terrain sampler benchmark observed zero caller-thread allocation on two warmed 100,000-sample passes; this does not measure full chunk generation or asynchronous worker allocations.

## Planning cost and current measurements

Measured on one thread with the manual checks, comparing the spill solver against the previous bounded routing on the same machine:

- Planning one tile: about 14 ms beside already planned tiles, about 31 ms for an isolated first tile, 2.65 MB allocated. Previously 18.5 ms. A tile covers about 171,000 chunks at normal preset scale.
- Warm column sample on mixed fixtures: about 1.6 µs, of which continent and river work is about 0.58 µs. Previously about 1.8 µs.
- Chunk noise stage: 2.0 to 3.1 ms per chunk without erosion and 26 to 29 ms with erosion, the same as the previous routing within noise. Erosion dominates.

Full-server generation speed has not been measured.

Three-seed checks at this revision: 75 tiles and 34,200 overlapping nodes identical; 243 tiles with every land node reached, every river ending at the ocean or an inland sea (one inland sea across the three seeds) and no unplanned sinks; 2,958 transition edges and 1,279 junctions with no upward water step and no spread in junction level; no crossing channels; 120 steepest falls walked block by block with no pair of neighbouring water columns failing to share a face; wetlands on 0.4% to 3.8% of land nodes with no leaking pool.
