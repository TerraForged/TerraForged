package com.terraforged.mod.mixin.common;

import com.terraforged.mod.compat.voxy.FarScratch;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

@Mixin(TreeFeature.class)
public class MixinTreeFeature {
    /**
     * A tree grown for far ground is not told how far each of its leaves is from a log, which only their decay
     * goes by and which nothing far off shows. Most of the time a tree takes to grow is spent working that out.
     * The shape given back is empty and of no size, so that the blocks round the tree are not gone over either.
     */
    @Inject(method = "updateLeaves(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/world/level/levelgen/structure/BoundingBox;Ljava/util/Set;Ljava/util/Set;Ljava/util/Set;)Lnet/minecraft/world/phys/shapes/DiscreteVoxelShape;", at = @At("HEAD"), cancellable = true)
    private static void terraforged$farLeaves(LevelAccessor level, BoundingBox box, Set<BlockPos> logs, Set<BlockPos> decorations,
                                              Set<BlockPos> roots, CallbackInfoReturnable<DiscreteVoxelShape> result) {
        if (level instanceof FarScratch) result.setReturnValue(new BitSetDiscreteVoxelShape(0, 0, 0));
    }
}
