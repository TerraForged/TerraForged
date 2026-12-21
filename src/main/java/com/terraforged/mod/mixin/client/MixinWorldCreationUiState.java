package com.terraforged.mod.mixin.client;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.client.screen.WorldSettingsScreen;
import net.minecraft.client.gui.screens.worldselection.PresetEditor;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives TerraForged's world type its settings screen behind the create-world screen's Customize button. The game
 * keeps its editors in a fixed map and each loader opens that up in its own way, so the editor is handed over
 * where the map is read instead.
 */
@Mixin(WorldCreationUiState.class)
public abstract class MixinWorldCreationUiState {
    @Inject(method = "getPresetEditor()Lnet/minecraft/client/gui/screens/worldselection/PresetEditor;", at = @At("RETURN"), cancellable = true)
    private void onGetPresetEditor(CallbackInfoReturnable<PresetEditor> cir) {
        if (cir.getReturnValue() != null) return;

        var preset = ((WorldCreationUiState) (Object) this).getWorldType().preset();
        if (preset == null) return;

        boolean ours = preset.unwrapKey().map(key -> key.identifier().getNamespace().equals(TerraForged.MODID)).orElse(false);
        if (ours) cir.setReturnValue(WorldSettingsScreen::new);
    }
}
