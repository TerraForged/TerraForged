package com.terraforged.mod.platform.fabric.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Opens the mod's page of options from ModMenu's list of mods, where ModMenu is installed. */
public class TFModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return TFConfigScreen::new;
    }
}
