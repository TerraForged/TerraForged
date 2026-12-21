package com.terraforged.mod.worldgen.biome.surface;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * How far each column of a chunk is from the pieces of a surface structure, as a weight from 0 on a piece to 1 at
 * {@link #FADE} blocks or more away. Passes that shape the ground after structures are placed scale themselves by it,
 * so a village keeps the ground its pieces were built on.
 */
public final class StructureClearance {
    public static final int FADE = 12;

    private final float[] weights;

    private StructureClearance(float[] weights) {
        this.weights = weights;
    }

    /** Null when no surface structure piece comes within {@link #FADE} blocks of the chunk. */
    public static StructureClearance of(ChunkPos chunkPos, WorldGenLevel region, StructureManager structures) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int maxX = minX + 15;
        int maxZ = minZ + 15;

        // 1. Gather the pieces near the chunk from the starts referenced here and by its neighbours
        Set<StructureStart> starts = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int cz = chunkPos.z - 1; cz <= chunkPos.z + 1; cz++) {
            for (int cx = chunkPos.x - 1; cx <= chunkPos.x + 1; cx++) {
                var references = region.getChunk(cx, cz, ChunkStatus.STRUCTURE_REFERENCES).getAllReferences();
                for (var entry : references.entrySet()) {
                    if (entry.getKey().step() != GenerationStep.Decoration.SURFACE_STRUCTURES) continue;

                    // A neighbour can refer to a start one chunk beyond what the region may read, which would throw.
                    var readable = new LongOpenHashSet(entry.getValue());
                    readable.removeIf((long start) -> !region.hasChunk(ChunkPos.getX(start), ChunkPos.getZ(start)));
                    structures.fillStartsForStructure(entry.getKey(), readable, starts::add);
                }
            }
        }

        List<BoundingBox> boxes = new ArrayList<>();
        for (var start : starts) {
            for (var piece : start.getPieces()) {
                var box = piece.getBoundingBox();
                if (box.maxX() < minX - FADE || box.minX() > maxX + FADE) continue;
                if (box.maxZ() < minZ - FADE || box.minZ() > maxZ + FADE) continue;
                boxes.add(box);
            }
        }

        if (boxes.isEmpty()) return null;

        // 2. Weigh each column by its distance to the nearest piece, eased so the fade has no edge at either end
        float fade2 = FADE * FADE;
        float[] weights = new float[256];
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = minX + dx;
                int z = minZ + dz;

                float nearest2 = fade2;
                for (var box : boxes) {
                    int ox = Math.max(0, Math.max(box.minX() - x, x - box.maxX()));
                    int oz = Math.max(0, Math.max(box.minZ() - z, z - box.maxZ()));
                    nearest2 = Math.min(nearest2, ox * ox + oz * oz);
                }

                float t = (float) Math.sqrt(nearest2) / FADE;
                weights[dz * 16 + dx] = t * t * (3 - 2 * t);
            }
        }

        return new StructureClearance(weights);
    }

    /** The weight at a column given in chunk-local coordinates. */
    public float weight(int dx, int dz) {
        return weights[(dz & 15) * 16 + (dx & 15)];
    }
}
