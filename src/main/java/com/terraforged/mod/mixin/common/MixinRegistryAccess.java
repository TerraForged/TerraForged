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

package com.terraforged.mod.mixin.common;

import com.mojang.serialization.DynamicOps;
import com.terraforged.mod.hooks.RegistryAccessUtil;
import com.terraforged.mod.hooks.RegistryContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.RegistryOps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RegistryOps.class)
public class MixinRegistryAccess implements RegistryContext {
    @Shadow
    @Final
    private RegistryOps.RegistryInfoLookup lookupProvider;

    @Unique
    private RegistryAccess terraforged$registries;

    public RegistryAccess terraforged$getRegistries() {
        if (terraforged$registries != null) return terraforged$registries;
        return lookupProvider instanceof RegistryContext context ? context.terraforged$getRegistries() : null;
    }

    public void terraforged$setRegistries(RegistryAccess access) {
        terraforged$registries = access;
    }

    @Inject(method = "create(Lcom/mojang/serialization/DynamicOps;Lnet/minecraft/resources/RegistryOps$RegistryInfoLookup;)Lnet/minecraft/resources/RegistryOps;", at = @At("RETURN"))
    private static <T> void captureContext(DynamicOps<T> ops, RegistryOps.RegistryInfoLookup lookup, CallbackInfoReturnable<RegistryOps<T>> cir) {
        if (lookup instanceof RegistryContext context) {
            ((RegistryContext) cir.getReturnValue()).terraforged$setRegistries(context.terraforged$getRegistries());
        }
    }
    @Inject(method = "create(Lcom/mojang/serialization/DynamicOps;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/resources/RegistryOps;", at = @At("RETURN"))
    private static <T> void captureAccess(DynamicOps<T> ops, HolderLookup.Provider provider, CallbackInfoReturnable<RegistryOps<T>> cir) {
        var access = provider instanceof RegistryAccess registries ? registries : RegistryAccessUtil.fromLookups(provider.listRegistries());
        ((RegistryContext) cir.getReturnValue()).terraforged$setRegistries(access);
    }
    @Inject(method = "withParent(Lcom/mojang/serialization/DynamicOps;)Lnet/minecraft/resources/RegistryOps;", at = @At("RETURN"))
    private <T> void copyContext(DynamicOps<T> parent, CallbackInfoReturnable<RegistryOps<T>> cir) {
        ((RegistryContext) cir.getReturnValue()).terraforged$setRegistries(terraforged$getRegistries());
    }
}
