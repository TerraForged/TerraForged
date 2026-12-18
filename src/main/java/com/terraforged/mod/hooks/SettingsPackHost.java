package com.terraforged.mod.hooks;

import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;

/** The create-world screen, as the settings screen sees it. */
public interface SettingsPackHost {
    /**
     * Writes the options to a data pack among those the new world will be given, turns it on, and loads the
     * world's data again with it. The create-world screen is shown again once that is done.
     */
    void terraforged$applySettingsPack(StrathfallOptions options);
}
