import com.terraforged.strathfall.world.Settings;

/** The settings the checks simulate with: Minecraft's levels, and no Hytale structures or caves. */
final class Worlds {
    private Worlds() {}

    static Settings settings() {
        final Settings settings = new Settings();
        settings.seaLevel = 63;
        settings.maxHeight = 383;
        settings.bottom = -64;
        settings.minorStructureSpacing = 0;
        settings.structureSpacing = 0;
        settings.settlementSpacing = 0;
        settings.dungeonSpacing = 0;
        settings.caveDensity = 0.0;
        settings.caveEntranceSpacing = 0;

        return settings;
    }
}
