/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.mod.worldgen.terrain;

import com.terraforged.noise.util.NoiseUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Shapes a chunk's ground to the structures standing on it: ground is built up to the level of each rigid piece, falls
 * away as a bank round it, and is cleared from the space the piece takes up. {@link StructureLevelling} has already
 * lifted the pieces of surface structures onto the ground, so little is left to clear there.
 */
public class StructureTerrain {
    /** How far a bank reaches. The game tells a chunk of structures no further off than 12 blocks. */
    private static final int BANK = 12;
    /** How far a bank keeps to a slope that can be walked. */
    private static final int BANK_WALK = 4;
    /** Where a bank too tall to have met the ground starts to be brought down to it. */
    private static final int BANK_FADE = 8;

    private static final Predicate<Structure> TERRAIN_MODIFIED = f -> f.terrainAdaptation() == TerrainAdjustment.BEARD_BOX || f.terrainAdaptation() == TerrainAdjustment.BEARD_THIN;

    protected final List<StructurePiece> rigids = new ArrayList<>();

    protected final BlockState air = Blocks.AIR.defaultBlockState();
    protected final BlockState solid = Blocks.STONE.defaultBlockState();
    protected final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    public StructureTerrain(ChunkAccess chunk, StructureManager manager) {
        var chunkPos = chunk.getPos();

        manager.startsForStructure(chunkPos, TERRAIN_MODIFIED).forEach(start -> {
            for (var piece : start.getPieces()) {
                if (!piece.isCloseToChunk(chunkPos, BANK)) continue;

                if (!(piece instanceof PoolElementStructurePiece element) || isRigid(element)) {
                    this.rigids.add(piece);
                }
            }
        });
    }

    public void modify(int x, int z, ChunkAccess chunk) {
        if (rigids.isEmpty()) return;

        int firstFree = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) + 1;
        int raised = raisedGround(x, z, firstFree, rigids);
        for (int py = firstFree; py < raised; py++) {
            chunk.setBlockState(pos.set(x, py, z), solid);
        }

        for (var piece : rigids) {
            if (covers(piece.getBoundingBox(), x, z)) {
                carveTerrain(x, z, raised - 1, chunk, piece);
            }
        }
    }

    /**
     * The first free height of a column once the ground is built up for the given pieces. Under a piece that is the
     * piece's own level, the lowest where several overlap; elsewhere it is the highest bank of those that reach it.
     */
    static int raisedGround(int x, int z, int firstFree, List<StructurePiece> pieces) {
        int under = Integer.MAX_VALUE;
        float bank = firstFree;

        for (var piece : pieces) {
            var bounds = piece.getBoundingBox();
            int dx = getDist(x, bounds.minX(), bounds.maxX());
            int dz = getDist(z, bounds.minZ(), bounds.maxZ());
            int distance2 = dx * dx + dz * dz;
            if (distance2 >= BANK * BANK) continue;

            int level = getPieceY(piece);
            if (distance2 == 0) {
                under = Math.min(under, level);
            } else if (level > firstFree) {
                bank = Math.max(bank, bank(level, firstFree, NoiseUtil.sqrt(distance2)));
            }
        }

        return under == Integer.MAX_VALUE ? NoiseUtil.round(bank) : Math.max(firstFree, under);
    }

    /** Falls a block at a time near the piece, so paths can climb it, and steepens further out to meet the ground. */
    private static float bank(int level, int ground, float distance) {
        float steepening = Math.max(0F, distance - BANK_WALK);
        float height = level - distance - steepening * steepening / 8F;
        if (height <= ground) return ground;

        float fade = NoiseUtil.clamp((distance - BANK_FADE) / (BANK - BANK_FADE), 0, 1);
        return NoiseUtil.lerp(height, ground, fade * fade * (3 - 2 * fade));
    }

    protected void carveTerrain(int x, int z, int surface, ChunkAccess chunk, StructurePiece piece) {
        var bounds = piece.getBoundingBox();
        int minY = getPieceY(piece);
        int maxY = bounds.maxY();

        if (surface > maxY + 5) {
            float alpha = getEllipseDistAlpha(x, z, bounds);
            float depth = (surface - maxY) * 0.5F;
            maxY += NoiseUtil.round(depth * alpha);
        }

        for (int py = minY; py <= Math.min(maxY, surface); py++) {
            chunk.setBlockState(pos.set(x, py, z), air);
        }
    }

    protected static float getEllipseDistAlpha(int x, int z, BoundingBox bounds) {
        float radiusX = bounds.getXSpan() * 0.5F;
        float radiusZ = bounds.getZSpan() * 0.5F;
        float centerX = (bounds.minX() + bounds.maxX()) * 0.5F;
        float centerZ = (bounds.minZ() + bounds.maxZ()) * 0.5F;
        float dx = x - centerX;
        float dz = z - centerZ;
        float qx = (dx * dx) / (radiusX * radiusX);
        float qz = (dz * dz) / (radiusZ * radiusZ);
        return NoiseUtil.clamp(1 - qx - qz, 0, 1);
    }

    static boolean isRigid(PoolElementStructurePiece piece) {
        return piece.getElement().getProjection() == StructureTemplatePool.Projection.RIGID;
    }

    /** Whether a bank round one piece can come under the other. */
    static boolean inReach(BoundingBox a, BoundingBox b) {
        return b.intersects(a.minX() - BANK, a.minZ() - BANK, a.maxX() + BANK, a.maxZ() + BANK);
    }

    static boolean covers(BoundingBox bounds, int x, int z) {
        return x >= bounds.minX() && x <= bounds.maxX() && z >= bounds.minZ() && z <= bounds.maxZ();
    }

    /** The first free height of the ground a piece is made to stand on. */
    static int getPieceY(StructurePiece piece) {
        int y = piece.getBoundingBox().minY();
        if (piece instanceof PoolElementStructurePiece element) {
            y += element.getGroundLevelDelta();
        }
        return y;
    }

    private static int getDist(int pos, int min, int max) {
        return Math.max(0, Math.max(min - pos, pos - max));
    }
}
