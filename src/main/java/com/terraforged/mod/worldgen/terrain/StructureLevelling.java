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

import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Lifts the pieces of villages and the like onto the ground. The game sets a piece's height from the single column
 * where it joins its street, so on a slope the uphill side of the piece would stand inside the hill. Here it rises to
 * the highest ground under it, and {@link StructureTerrain} builds the ground up beneath.
 */
public final class StructureLevelling {
    /** The most a piece is lifted, so that one lying across a cliff does not end up on a tower. */
    private static final int MAX_LIFT = 16;
    /** How far from the ground the first piece may stand for the structure to count as standing on it. */
    private static final int SURFACE_RANGE = 4;

    /** The first free height of a column, above any water. */
    @FunctionalInterface
    public interface Ground {
        int firstFree(int x, int z);
    }

    private StructureLevelling() {}

    /** Must run before the start is shared: it moves the start's pieces, and the start caches their bounds once asked. */
    public static void apply(StructureStart start, Ground ground, int maxY) {
        var structure = start.getStructure();
        if (structure.terrainAdaptation() != TerrainAdjustment.BEARD_THIN) return;
        if (structure.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) return;
        if (!standsOnGround(start.getPieces(), ground)) return;

        // 1. Find the highest ground under each group of pieces
        var groups = rigidGroups(start.getPieces());
        for (var group : groups) group.reach(ground, List.of());

        // 2. Settle them from the highest down. A bank only ever reaches ground lower than its own piece, so a group
        // that is settled is never buried by a later one, and the rest are raised onto its bank.
        var waiting = new ArrayList<>(groups);
        while (!waiting.isEmpty()) {
            var next = Collections.max(waiting, Comparator.comparingInt(group -> group.highest));
            waiting.remove(next);

            // 3. Lift it there, or as far as the pieces above it leave room
            int lift = Math.min(Math.min(next.highest - next.level(), MAX_LIFT), maxY - next.top());
            while (lift > 0 && next.collides(lift, groups)) lift--;
            if (lift > 0) next.lift(lift);

            for (var group : waiting) group.reach(ground, next.pieces);
        }
    }

    private static boolean standsOnGround(List<StructurePiece> pieces, Ground ground) {
        if (pieces.isEmpty() || !(pieces.get(0) instanceof PoolElementStructurePiece first)) return false;

        var centre = first.getBoundingBox().getCenter();
        int level = StructureTerrain.getPieceY(first);
        return Math.abs(level - ground.firstFree(centre.getX(), centre.getZ())) <= SURFACE_RANGE;
    }

    /** Rigid pieces gathered with those joined rigidly to them, such as a house with its villagers. */
    private static List<Group> rigidGroups(List<StructurePiece> pieces) {
        var groups = new ArrayList<Group>();
        for (var piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece element) || !StructureTerrain.isRigid(element)) continue;

            var group = piece == pieces.get(0) ? null : parentGroup(element, groups);
            if (group == null) {
                group = new Group();
                groups.add(group);
            }
            group.pieces.add(piece);
        }
        for (var group : groups) group.highest = group.level();
        return groups;
    }

    /**
     * The group of the piece this one was joined to, or null when that was not a rigid one. A piece's first junction is
     * the one to its parent, and its source is the parent's jigsaw block, so it lies inside the parent.
     */
    private static Group parentGroup(PoolElementStructurePiece piece, List<Group> groups) {
        if (piece.getJunctions().isEmpty()) return null;

        var junction = piece.getJunctions().get(0);
        if (junction.getDestProjection() != StructureTemplatePool.Projection.RIGID) return null;

        int level = StructureTerrain.getPieceY(piece);
        for (var group : groups) {
            if (group.level() != level) continue;
            for (var other : group.pieces) {
                if (StructureTerrain.covers(other.getBoundingBox(), junction.getSourceX(), junction.getSourceZ())) return group;
            }
        }
        return null;
    }

    /** Pieces that share one level and move together. */
    private static final class Group {
        final List<StructurePiece> pieces = new ArrayList<>();
        /** The highest the ground is known to come under any of the pieces, and at least their level. */
        int highest;

        int level() {
            return StructureTerrain.getPieceY(pieces.get(0));
        }

        int top() {
            int top = Integer.MIN_VALUE;
            for (var piece : pieces) top = Math.max(top, piece.getBoundingBox().maxY());
            return top;
        }

        /** Raises {@link #highest} to the ground under the pieces, as it is once built up for the given others. */
        void reach(Ground ground, List<StructurePiece> others) {
            for (var piece : pieces) {
                var bounds = piece.getBoundingBox();
                if (!others.isEmpty() && others.stream().noneMatch(other -> StructureTerrain.inReach(bounds, other.getBoundingBox()))) continue;

                for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                    for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                        highest = Math.max(highest, StructureTerrain.raisedGround(x, z, ground.firstFree(x, z), others));
                    }
                }
            }
        }

        void lift(int blocks) {
            for (var piece : pieces) piece.move(0, blocks, 0);
        }

        /** Whether lifting the pieces would bring them into another group's that they are clear of now. */
        boolean collides(int lift, List<Group> groups) {
            for (var other : groups) {
                if (other == this) continue;
                for (var obstacle : other.pieces) {
                    for (var piece : pieces) {
                        var bounds = piece.getBoundingBox();
                        if (obstacle.getBoundingBox().intersects(bounds.moved(0, lift, 0))
                                && !obstacle.getBoundingBox().intersects(bounds)) return true;
                    }
                }
            }
            return false;
        }
    }
}
