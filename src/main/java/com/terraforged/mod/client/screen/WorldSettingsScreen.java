package com.terraforged.mod.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.hooks.SettingsPackHost;
import com.terraforged.mod.worldgen.Generator;
import com.terraforged.mod.worldgen.GeneratorPreset;
import com.terraforged.mod.worldgen.datapack.DataPackExporter;
import com.terraforged.mod.worldgen.noise.ContinentMode;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions.Option;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallPresets;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallPresets.Preset;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import com.terraforged.strathfall.preview.TilePreview;
import com.terraforged.strathfall.preview.WorldPreview;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.levelgen.WorldOptions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The settings of a TerraForged world, with a map of the world they make. The map is the world's own simulation
 * run coarsely ({@link WorldPreview}), worked out again a moment after a setting or the seed changes; it can be
 * dragged about and zoomed with the wheel, and drawn in several layers.
 *
 * <p>The simulation and the drawing of the map each have a thread of their own, so the screen never waits for
 * either: the last picture drawn is moved and stretched under the mouse until a new one arrives.
 *
 * <p>The panel beside the map shows either the sliders or the presets ({@link StrathfallPresets}): the built-in
 * ones and the player's own, which are saved to and read from a folder of the config. Both are drawn by this one
 * screen, because closing it stops the threads that work out the map.
 */
public class WorldSettingsScreen extends Screen {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(TerraForged.MODID, "world_preview");
    private static final int MARGIN = 8;
    private static final int TOP = 24;
    private static final int ROW = 22;
    private static final int HEADING = 14;
    /** How long after the last change to a setting the world is worked out again, in milliseconds. */
    private static final long SETTLE = 200L;
    /** The closest the map zooms, in blocks to a pixel of the screen's layout: any closer and the cells of the map, 64 blocks each, begin to show. */
    private static final double CLOSEST = 16.0;
    private static final int LARGEST_TEXTURE = 2048;
    private static final int ENTRY = 16;
    private static final int DESCRIPTION_LINE = 10;
    private static final Path PRESETS = DataPackExporter.CONFIG_DIR.resolve("presets");

    private final CreateWorldScreen parent;
    private final TerrainLevels levels;
    private final StrathfallOptions options;
    private String seed;
    private WorldPreview.Layer layer = WorldPreview.Layer.WORLD;

    // The map's place on the screen, and what of the world it shows.
    private int mapX, mapY, mapWidth, mapHeight;
    private double centreX, centreZ;
    /** Blocks to a pixel of the screen's layout; zero until the map has first been fitted to the screen. */
    private double zoom;
    private boolean dragging;

    // The list of sliders.
    private int listX, listTop, listBottom, listWidth;
    private int listHeight;
    private double scroll;
    private final List<Row> rows = new ArrayList<>();
    private EditBox seedBox;

    // The presets, and the one the settings were last taken from or saved as.
    private List<Preset> presets;
    private Preset selected;
    private boolean presetView;
    private double presetScroll;
    private int presetHeight;
    private final List<PresetRow> presetRows = new ArrayList<>();
    private String presetName = "";
    /** The player's preset the delete button has been pressed once for: a second press deletes it. */
    private Preset deleting;
    private Component presetFailure;
    private Button saveButton;

    // Working out the world. All of these are touched on the render thread alone.
    private final ExecutorService simulator = Executors.newSingleThreadExecutor(daemon("TerraForged-Preview"));
    private WorldPreview preview;
    private int changes;
    private long simulateAt;
    private boolean simulating;
    /** Whether the last drawing may have left parts of an endless world blank, and one is being worked out. */
    private boolean more;
    private boolean extending;
    private String failure;

    // Drawing it.
    private final ExecutorService painter = Executors.newSingleThreadExecutor(daemon("TerraForged-Preview-Paint"));
    private DynamicTexture texture;
    private Picture shown;
    private boolean painting;
    private boolean stale;
    private boolean closed;

    /** One slider, or the heading over a group of them when it has none, or the preset's name when it has neither. */
    private record Row(Component heading, OptionSlider slider, int offset) {}

    /** One preset in the list with its description under it, or a line of text over or among them when it has none. */
    private record PresetRow(Component text, Preset preset, List<FormattedCharSequence> description, int offset, boolean note) {
        int height() {
            return description.isEmpty() ? ENTRY : ENTRY + description.size() * DESCRIPTION_LINE + 2;
        }
    }

    /** A drawn piece of the map: what it shows and its pixels, row by row as 0xAARRGGBB. */
    private record Picture(WorldPreview preview, WorldPreview.Layer layer, double west, double north,
                           double blocksPerPixel, int width, int height, int[] pixels) {}

    public WorldSettingsScreen(CreateWorldScreen parent, WorldCreationContext context) {
        super(Component.translatable("terraforged.settings.title"));
        this.parent = parent;

        if (context.selectedDimensions().overworld() instanceof Generator generator) {
            this.levels = generator.getLevels().copy();
            this.options = generator.getStrathfallOptions().copy();
        } else {
            this.levels = TerrainLevels.DEFAULT.get().copy();
            this.options = new StrathfallOptions();
        }

        // A world made with no seed given takes one at random as it is made; the map needs to know it now.
        var given = parent.getUiState().getSeed();
        this.seed = given == null || given.isBlank() ? randomSeed() : given;
        this.simulateAt = System.currentTimeMillis();

        readPresets();
        this.selected = presets.stream().filter(preset -> preset.options().equals(options)).findFirst().orElse(null);
    }

    private static String randomSeed() {
        return Long.toString(ThreadLocalRandom.current().nextLong());
    }

    private static ThreadFactory daemon(String name) {
        return task -> {
            var thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    /** The seed as the generator will have it. */
    private int seedValue() {
        return (int) WorldOptions.parseSeed(seed).orElse(0L);
    }

    @Override
    protected void init() {
        int panelWidth = Mth.clamp(width / 3, 150, 230);
        int panelX = width - panelWidth - MARGIN;
        int bottom = height - 28;

        mapX = MARGIN;
        mapY = TOP;
        mapWidth = Math.max(16, panelX - MARGIN - mapX);
        mapHeight = Math.max(16, height - MARGIN - mapY);
        if (zoom == 0) fit();

        seedBox = new EditBox(font, panelX + 1, TOP + 1, panelWidth - 56, 18, Component.translatable("terraforged.settings.seed"));
        seedBox.setMaxLength(32);
        seedBox.setValue(seed);
        seedBox.setResponder(value -> {
            if (!value.equals(seed)) {
                seed = value;
                changed();
            }
        });
        addRenderableWidget(seedBox);
        addRenderableWidget(Button.builder(Component.translatable("terraforged.settings.random"), button -> seedBox.setValue(randomSeed()))
                .bounds(panelX + panelWidth - 50, TOP, 50, 20).build());

        int halfWidth = (panelWidth - 4) / 2;
        addRenderableWidget(CycleButton.<WorldPreview.Layer>builder(value -> Component.translatable("terraforged.layer." + value.name().toLowerCase(Locale.ROOT)), layer)
                .withValues(WorldPreview.Layer.values())
                .create(panelX, TOP + 24, halfWidth, 20, Component.translatable("terraforged.settings.layer"), (button, value) -> {
                    layer = value;
                    stale = true;
                }));
        addRenderableWidget(CycleButton.onOffBuilder(options.endless())
                .create(panelX + panelWidth - halfWidth, TOP + 24, halfWidth, 20, Component.translatable("terraforged.settings.endless"), (button, value) -> endless(value)));

        int third = (panelWidth - 8) / 3;
        addRenderableWidget(Button.builder(Component.translatable("terraforged.settings.reset"), button -> reset())
                .bounds(panelX, bottom, third, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(panelX + third + 4, bottom, third, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> apply())
                .bounds(panelX + panelWidth - third, bottom, third, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("terraforged.settings.tab.settings"), button -> view(false))
                .bounds(panelX, TOP + 48, halfWidth, 20).build()).active = presetView;
        addRenderableWidget(Button.builder(Component.translatable("terraforged.settings.tab.presets"), button -> view(true))
                .bounds(panelX + panelWidth - halfWidth, TOP + 48, halfWidth, 20).build()).active = !presetView;

        // The sliders and the presets are drawn here rather than by the screen, so they can be cut off at the edges of their list.
        listX = panelX;
        listTop = TOP + 72;
        listWidth = panelWidth - 6;
        rows.clear();
        saveButton = null;
        if (presetView) {
            listBottom = bottom - 52;
            initPresets(panelX, panelWidth, bottom, third);
            stale = true;
            return;
        }

        listBottom = bottom - 4;
        rows.add(new Row(null, null, 0));
        int offset = HEADING;
        String group = null;
        for (Option option : StrathfallOptions.OPTIONS) {
            if (option == StrathfallOptions.ENDLESS) continue;
            if (!option.group().equals(group)) {
                group = option.group();
                rows.add(new Row(Component.translatable("terraforged.group." + group), null, offset));
                offset += HEADING;
            }
            var slider = new OptionSlider(option, listWidth);
            rows.add(new Row(null, addWidget(slider), offset));
            offset += ROW;
        }
        listHeight = offset;
        arrange();
        stale = true;
    }

    private void initPresets(int panelX, int panelWidth, int bottom, int third) {
        presetRows.clear();
        int offset = 0;
        for (boolean builtIn : new boolean[] {true, false}) {
            presetRows.add(new PresetRow(Component.translatable(builtIn ? "terraforged.settings.preset.builtin" : "terraforged.settings.preset.yours"), null, List.of(), offset, false));
            offset += HEADING;
            boolean any = false;
            for (Preset preset : presets) {
                if (preset.builtIn() != builtIn) continue;
                var lines = preset.description().isEmpty() ? List.<FormattedCharSequence>of() : font.split(description(preset), listWidth - 12);
                var row = new PresetRow(null, preset, lines, offset, false);
                presetRows.add(row);
                offset += row.height();
                any = true;
            }
            if (!any) {
                presetRows.add(new PresetRow(Component.translatable("terraforged.settings.preset.none"), null, List.of(), offset, true));
                offset += ENTRY;
            }
        }
        presetHeight = offset;
        presetScroll = Mth.clamp(presetScroll, 0, Math.max(0, presetHeight - (listBottom - listTop)));

        var nameBox = new EditBox(font, panelX + 1, bottom - 47, panelWidth - 2, 18, Component.translatable("terraforged.settings.preset.name"));
        nameBox.setMaxLength(StrathfallPresets.LONGEST_NAME);
        nameBox.setHint(Component.translatable("terraforged.settings.preset.name").withStyle(ChatFormatting.DARK_GRAY));
        nameBox.setValue(presetName);
        nameBox.setResponder(value -> {
            presetName = value;
            updateSave();
        });
        addRenderableWidget(nameBox);

        saveButton = addRenderableWidget(Button.builder(Component.translatable("terraforged.settings.preset.save"), button -> savePreset())
                .bounds(panelX, bottom - 24, third, 20).build());
        updateSave();

        boolean confirming = deleting != null && deleting.equals(selected);
        addRenderableWidget(Button.builder(Component.translatable(confirming ? "terraforged.settings.preset.confirm" : "terraforged.settings.preset.delete"),
                this::deletePreset).bounds(panelX + third + 4, bottom - 24, third, 20).build()).active = selected != null && !selected.builtIn();

        addRenderableWidget(Button.builder(Component.translatable("terraforged.settings.preset.folder"), button -> openPresetFolder())
                .bounds(panelX + panelWidth - third, bottom - 24, third, 20).build());
    }

    // ---- presets ----

    private void readPresets() {
        var all = new ArrayList<>(StrathfallPresets.builtIn());
        all.addAll(StrathfallPresets.user(PRESETS));
        presets = all;
        // The selected preset as it is read now, if it is still there; one that has gone stays selected as it was.
        if (selected != null) {
            for (Preset preset : presets) {
                if (preset.builtIn() == selected.builtIn() && preset.id().equalsIgnoreCase(selected.id())) selected = preset;
            }
        }
    }

    private static Component title(Preset preset) {
        return preset.builtIn() ? Component.translatable(preset.name()) : Component.literal(preset.name());
    }

    private static Component description(Preset preset) {
        return preset.builtIn() ? Component.translatable(preset.description()) : Component.literal(preset.description());
    }

    private boolean modified() {
        return selected != null && !selected.options().equals(options);
    }

    /** The selected preset's name, said to be modified once the settings no longer match it. */
    private Component presetTitle() {
        if (selected == null) return Component.translatable("terraforged.settings.preset.custom");
        return modified() ? Component.translatable("terraforged.settings.preset.modified", title(selected)) : title(selected);
    }

    private void view(boolean presets) {
        presetView = presets;
        deleting = null;
        presetFailure = null;
        // The player may have put files in the folder, or taken them out, since the list was read.
        if (presets) readPresets();
        rebuildWidgets();
    }

    /** Takes every setting from a preset; the seed is kept. */
    private void load(Preset preset) {
        selected = preset;
        deleting = null;
        presetFailure = null;
        if (!preset.builtIn()) presetName = preset.name();
        for (Option option : StrathfallOptions.OPTIONS) {
            options.set(option, preset.options().get(option));
        }
        fit();
        rebuildWidgets();
        changed();
    }

    /**
     * The file the preset named in the box is saved as: the selected one of the player's own while its name is
     * left as it is, so a preset read from a file of another name is not saved twice.
     */
    private String saveId() {
        if (selected != null && !selected.builtIn() && selected.name().equals(presetName.strip())
                && StrathfallPresets.isFileId(selected.id())) {
            return selected.id();
        }
        return StrathfallPresets.fileId(presetName);
    }

    /** A built-in preset's name may not be taken, so the two are never told apart by their place in the list alone. */
    private boolean canSave() {
        if (saveId() == null) return false;
        String name = presetName.strip();
        return presets.stream().noneMatch(preset -> preset.builtIn() && title(preset).getString().equalsIgnoreCase(name));
    }

    private void updateSave() {
        if (saveButton == null) return;
        String id = saveId();
        // Windows does not tell file names apart by case.
        boolean replaces = id != null && presets.stream().anyMatch(preset -> !preset.builtIn() && preset.id().equalsIgnoreCase(id));
        saveButton.setMessage(Component.translatable(replaces ? "terraforged.settings.preset.replace" : "terraforged.settings.preset.save"));
        saveButton.active = canSave();
    }

    private void savePreset() {
        if (!canSave()) return;
        try {
            var saved = StrathfallPresets.save(PRESETS, saveId(), presetName, options);
            selected = saved;
            presetFailure = null;
        } catch (IOException | RuntimeException e) {
            TerraForged.LOG.warn("Could not save the preset {}", presetName, e);
            presetFailure = Component.translatable("terraforged.settings.preset.save_failed", String.valueOf(e.getMessage()));
        }
        deleting = null;
        readPresets();
        rebuildWidgets();
    }

    private void deletePreset(Button button) {
        if (selected == null || selected.builtIn()) return;
        // The button is asked again rather than the screen built anew: the screen gives the pressed button the
        // focus after this, and a button of the screen before would then take a press of space or enter unseen.
        if (!selected.equals(deleting)) {
            deleting = selected;
            button.setMessage(Component.translatable("terraforged.settings.preset.confirm"));
            return;
        }
        try {
            StrathfallPresets.delete(PRESETS, selected);
            selected = null;
            presetFailure = null;
        } catch (IOException | RuntimeException e) {
            TerraForged.LOG.warn("Could not delete the preset {}", selected.id(), e);
            presetFailure = Component.translatable("terraforged.settings.preset.delete_failed", String.valueOf(e.getMessage()));
        }
        deleting = null;
        readPresets();
        rebuildWidgets();
    }

    private void openPresetFolder() {
        try {
            Files.createDirectories(PRESETS);
        } catch (IOException e) {
            TerraForged.LOG.warn("Could not make the preset folder {}", PRESETS, e);
        }
        Util.getPlatform().openPath(PRESETS);
    }

    /** Shows the whole world in the middle of the map, or of an endless one the four tiles round the origin. */
    private void fit() {
        centreX = 0;
        centreZ = 0;
        zoom = options.get(StrathfallOptions.WORLD_SIZE) * (options.endless() ? 2.0 : 1.04) / Math.min(mapWidth, mapHeight);
    }

    private double farthest() {
        return options.get(StrathfallOptions.WORLD_SIZE) * (options.endless() ? 5.0 : 1.56) / Math.min(mapWidth, mapHeight);
    }

    /** Turns the endless world on or off; every other setting is left as it is. */
    private void endless(boolean on) {
        options.set(StrathfallOptions.ENDLESS, on ? 1 : 0);
        fit();
        changed();
    }

    private void arrange() {
        scroll = Mth.clamp(scroll, 0, Math.max(0, listHeight - (listBottom - listTop)));
        for (Row row : rows) {
            if (row.slider == null) continue;
            int y = listTop + row.offset - (int) scroll;
            row.slider.setPosition(listX, y);
            row.slider.visible = y + 20 > listTop && y < listBottom;
        }
    }

    private void reset() {
        // Back to the selected preset, or with none to the default one.
        var defaults = selected != null ? selected.options() : StrathfallOptions.DEFAULT;
        for (Option option : StrathfallOptions.OPTIONS) {
            options.set(option, defaults.get(option));
        }
        for (Row row : rows) {
            if (row.slider != null) row.slider.read();
        }
        fit();
        rebuildWidgets();
        changed();
    }

    /** A setting or the seed has changed: the world is worked out again once the changes stop coming. */
    private void changed() {
        presetFailure = null;
        changes++;
        simulateAt = System.currentTimeMillis() + SETTLE;
    }

    private void apply() {
        var state = parent.getUiState();
        var applied = options.copy();
        var worldLevels = levels.copy();

        // The create-world screen keeps its widgets while this one is open, so its seed box is told as well.
        for (var child : parent.children()) {
            if (child instanceof EditBox box && box.getMessage().getContents() instanceof TranslatableContents text
                    && text.getKey().equals("selectWorld.enterSeed")) {
                box.setValue(seed);
            }
        }
        state.setSeed(seed);
        state.updateDimensions((registries, dimensions) -> dimensions.replaceOverworldGenerator(registries,
                GeneratorPreset.build(worldLevels, ContinentMode.STRATHFALL, applied, registries)));

        if ((Object) parent instanceof SettingsPackHost host) {
            host.terraforged$applySettingsPack(applied);
        } else {
            minecraft.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        closed = true;
        simulator.shutdownNow();
        painter.shutdownNow();
        minecraft.getTextureManager().release(TEXTURE);
        texture = null;
    }

    // ---- working out and drawing the world ----

    private void work() {
        long now = System.currentTimeMillis();
        if (simulateAt != 0 && now >= simulateAt && !simulating) {
            simulateAt = 0;
            simulating = true;
            int started = changes;
            int worldSeed = seedValue();
            var settings = options.settings(levels);
            boolean tiled = options.endless();
            simulator.execute(() -> {
                WorldPreview result = null;
                String error = null;
                try {
                    result = tiled ? TilePreview.build(worldSeed, settings) : WorldPreview.build(worldSeed, settings);
                } catch (Throwable t) {
                    error = String.valueOf(t.getMessage());
                    TerraForged.LOG.warn("World preview failed", t);
                }

                WorldPreview built = result;
                String failed = error;
                minecraft.execute(() -> {
                    if (closed) return;
                    simulating = false;
                    failure = failed;
                    if (built != null) {
                        preview = built;
                        stale = true;
                    }
                    // Something changed while this was worked out, so it is out of date already.
                    if (started != changes && simulateAt == 0) simulateAt = System.currentTimeMillis();
                });
            });
        }

        // An endless world is worked out a tile at a time, the ones the last drawing missed, nearest the middle first.
        if (more && !extending && !simulating && simulateAt == 0 && preview != null) {
            extending = true;
            var world = preview;
            simulator.execute(() -> {
                boolean added = false;
                try {
                    added = world.extend();
                } catch (Throwable t) {
                    TerraForged.LOG.warn("World preview could not be extended", t);
                }

                boolean grown = added;
                minecraft.execute(() -> {
                    if (closed) return;
                    extending = false;
                    if (world != preview) return;
                    more = grown;
                    if (grown) stale = true;
                });
            });
        }

        if (stale && !painting && preview != null) {
            stale = false;
            painting = true;
            double scale = minecraft.getWindow().getGuiScale();
            double fine = Math.min(scale, (double) LARGEST_TEXTURE / Math.max(mapWidth, mapHeight));
            int pixelsWide = Math.max(1, (int) (mapWidth * fine));
            int pixelsHigh = Math.max(1, (int) (mapHeight * fine));
            double blocksPerPixel = zoom / fine;
            double west = centreX - mapWidth * 0.5 * zoom;
            double north = centreZ - mapHeight * 0.5 * zoom;
            var world = preview;
            var drawn = layer;
            painter.execute(() -> {
                Picture picture = null;
                try {
                    int[] pixels = new int[pixelsWide * pixelsHigh];
                    world.render(drawn, west, north, blocksPerPixel, pixelsWide, pixelsHigh, pixels);
                    picture = new Picture(world, drawn, west, north, blocksPerPixel, pixelsWide, pixelsHigh, pixels);
                } catch (Throwable t) {
                    TerraForged.LOG.warn("World preview could not be drawn", t);
                }

                Picture done = picture;
                minecraft.execute(() -> {
                    if (closed) return;
                    painting = false;
                    if (done != null) {
                        show(done);
                        if (done.preview == preview && preview.endless() && !extending) more = true;
                    }
                });
            });
        }
    }

    private void show(Picture picture) {
        if (texture == null || texture.getPixels() == null || texture.getPixels().getWidth() != picture.width
                || texture.getPixels().getHeight() != picture.height) {
            texture = new DynamicTexture("terraforged_world_preview", picture.width, picture.height, false);
            minecraft.getTextureManager().register(TEXTURE, texture);
        }

        NativeImage image = texture.getPixels();
        int[] pixels = picture.pixels;
        for (int y = 0, i = 0; y < picture.height; y++) {
            for (int x = 0; x < picture.width; x++, i++) {
                image.setPixel(x, y, pixels[i]);
            }
        }
        texture.upload();
        shown = picture;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        work();
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawCenteredString(font, title, width / 2, 8, 0xffffffff);
        renderMap(graphics, mouseX, mouseY);
        renderList(graphics, mouseX, mouseY, partialTick);
    }

    private void renderMap(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(mapX - 1, mapY - 1, mapX + mapWidth + 1, mapY + mapHeight + 1, 0xff000000);
        graphics.fill(mapX, mapY, mapX + mapWidth, mapY + mapHeight, 0xff13325c);

        double west = centreX - mapWidth * 0.5 * zoom;
        double north = centreZ - mapHeight * 0.5 * zoom;

        graphics.enableScissor(mapX, mapY, mapX + mapWidth, mapY + mapHeight);
        if (shown != null && texture != null) {
            // The picture was drawn for some view; it is laid where that view now falls until a new one is drawn.
            float size = (float) (shown.blocksPerPixel / zoom);
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate((float) (mapX + (shown.west - west) / zoom), (float) (mapY + (shown.north - north) / zoom));
            pose.scale(size, size);
            graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, 0, 0, 0F, 0F, shown.width, shown.height, shown.width, shown.height);
            pose.popMatrix();

            if (shown.west != west || shown.north != north || shown.layer != layer || shown.preview != preview
                    || Math.abs(shown.blocksPerPixel * shown.width - zoom * mapWidth) > 1e-6 * zoom * mapWidth) {
                stale = true;
            }
        }
        graphics.disableScissor();

        // A bar of a round number of blocks, to tell distances by.
        double span = round(zoom * 70);
        int bar = (int) Math.round(span / zoom);
        int barX = mapX + mapWidth - bar - 6;
        int barY = mapY + mapHeight - 8;
        var label = Component.translatable("terraforged.settings.blocks", (long) span);
        int reach = Math.max(bar, font.width(label)) / 2 + 3;
        barX = Math.min(barX, mapX + mapWidth - 3 - bar / 2 - reach);
        graphics.fill(barX + bar / 2 - reach, barY - 12, barX + bar / 2 + reach, barY + 4, 0x90000000);
        graphics.fill(barX, barY, barX + bar, barY + 1, 0xffffffff);
        graphics.fill(barX, barY - 2, barX + 1, barY + 1, 0xffffffff);
        graphics.fill(barX + bar - 1, barY - 2, barX + bar, barY + 1, 0xffffffff);
        graphics.drawCenteredString(font, label, barX + bar / 2, barY - 10, 0xffffffff);

        Component status = null;
        boolean bad = failure != null || presetFailure != null;
        if (presetFailure != null) {
            status = presetFailure;
        } else if (failure != null) {
            status = Component.translatable("terraforged.settings.failed", failure);
        } else if (simulating || simulateAt != 0 || preview == null || extending) {
            status = Component.translatable("terraforged.settings.working");
        } else if (overMap(mouseX, mouseY)) {
            double x = west + (mouseX - mapX) * zoom;
            double z = north + (mouseY - mapY) * zoom;
            double half = preview.settings.worldSize * 0.5;
            if (preview.endless() || Math.abs(x) < half && Math.abs(z) < half) {
                status = Component.translatable("terraforged.settings.here", (long) Math.floor(x), (long) Math.floor(z),
                        Math.round(preview.settings.seaLevel + preview.height(x, z)), Math.round(preview.temperature(x, z)),
                        Math.round(Mth.clamp(preview.moisture(x, z) / 1.2, 0, 1) * 100));
            }
        }

        if (status != null) {
            int textWidth = Math.min(font.width(status), mapWidth - 8);
            graphics.fill(mapX + 3, mapY + 3, mapX + textWidth + 9, mapY + 16, 0x90000000);
            graphics.drawString(font, status, mapX + 6, mapY + 6, bad ? 0xffff8080 : 0xffffffff);
        }
    }

    /** The round number nearest below a length: 1, 2 or 5 and as many noughts as it takes. */
    private static double round(double length) {
        double power = Math.pow(10, Math.floor(Math.log10(Math.max(1, length))));
        double lead = length / power;
        return (lead >= 5 ? 5 : lead >= 2 ? 2 : 1) * power;
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (presetView) {
            renderPresets(graphics, mouseX, mouseY);
            return;
        }

        graphics.enableScissor(listX, listTop, listX + listWidth + 6, listBottom);
        boolean over = mouseY >= listTop && mouseY < listBottom;
        for (Row row : rows) {
            int y = listTop + row.offset - (int) scroll;
            if (row.slider != null) {
                // A slider cut off by the list's edge does not light up for a mouse beyond that edge.
                row.slider.render(graphics, over ? mouseX : -1, over ? mouseY : -1, partialTick);
            } else if (row.heading == null) {
                if (y + HEADING > listTop && y < listBottom) {
                    graphics.drawString(font, Component.translatable("terraforged.settings.preset", presetTitle()), listX + 2, y + 2, 0xffffffff);
                }
            } else if (y + HEADING > listTop && y < listBottom) {
                graphics.drawString(font, row.heading, listX + 2, y + 4, 0xffa0a0a0);
            }
        }
        graphics.disableScissor();
        renderScrollBar(graphics, listHeight, scroll);
    }

    private void renderPresets(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.enableScissor(listX, listTop, listX + listWidth + 6, listBottom);
        for (PresetRow row : presetRows) {
            int y = listTop + row.offset - (int) presetScroll;
            int rowHeight = row.height();
            if (y + rowHeight <= listTop || y >= listBottom) continue;
            if (row.preset == null) {
                graphics.drawString(font, row.text, listX + (row.note ? 6 : 2), y + 4, row.note ? 0xff707070 : 0xffa0a0a0);
                continue;
            }

            boolean chosen = row.preset.equals(selected);
            if (chosen) {
                graphics.fill(listX, y, listX + listWidth, y + rowHeight, 0xff808080);
                graphics.fill(listX + 1, y + 1, listX + listWidth - 1, y + rowHeight - 1, 0xff202020);
            } else if (presetAt(mouseX, mouseY) == row.preset) {
                graphics.fill(listX, y, listX + listWidth, y + rowHeight, 0x40ffffff);
            }
            graphics.drawString(font, chosen ? presetTitle() : title(row.preset), listX + 6, y + 4, 0xffffffff);
            for (int i = 0; i < row.description.size(); i++) {
                graphics.drawString(font, row.description.get(i), listX + 6, y + ENTRY + i * DESCRIPTION_LINE, 0xffa0a0a0);
            }
        }
        graphics.disableScissor();
        renderScrollBar(graphics, presetHeight, presetScroll);
    }

    private void renderScrollBar(GuiGraphics graphics, int height, double scrolled) {
        int view = listBottom - listTop;
        if (height <= view) return;

        int barX = listX + listWidth + 3;
        int length = Math.max(12, view * view / height);
        int at = listTop + (int) ((view - length) * scrolled / (height - view));
        graphics.fill(barX, listTop, barX + 3, listBottom, 0x60000000);
        graphics.fill(barX, at, barX + 3, at + length, 0xffc0c0c0);
    }

    /** The preset in the list under the mouse, if there is one. */
    private Preset presetAt(double mouseX, double mouseY) {
        if (!presetView || !overList(mouseX, mouseY) || mouseX >= listX + listWidth) return null;
        for (PresetRow row : presetRows) {
            int y = listTop + row.offset - (int) presetScroll;
            if (row.preset != null && mouseY >= y && mouseY < y + row.height()) return row.preset;
        }
        return null;
    }

    // ---- the mouse ----

    private boolean overMap(double x, double y) {
        return x >= mapX && x < mapX + mapWidth && y >= mapY && y < mapY + mapHeight;
    }

    private boolean overList(double x, double y) {
        return x >= listX && x < listX + listWidth + 6 && y >= listTop && y < listBottom;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (overMap(mouseX, mouseY)) {
            dragging = true;
            setFocused(null);
            return true;
        }
        if (presetView && overList(mouseX, mouseY)) {
            var preset = presetAt(mouseX, mouseY);
            if (preset != null && event.button() == 0) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                load(preset);
            }
            return true;
        }
        // The cut-off part of a slider at the list's edge lies under other things, and is not to be clicked.
        if (!overList(mouseX, mouseY)) {
            for (Row row : rows) {
                if (row.slider != null && row.slider.isMouseOver(mouseX, mouseY)) {
                    row.slider.visible = false;
                }
            }
            boolean handled = super.mouseClicked(event, doubleClick);
            arrange();
            return handled;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (dragging) {
            centreX -= dragX * zoom;
            centreZ -= dragY * zoom;
            hold();
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (overMap(mouseX, mouseY)) {
            // The block under the mouse stays under it.
            double x = centreX + (mouseX - mapX - mapWidth * 0.5) * zoom;
            double z = centreZ + (mouseY - mapY - mapHeight * 0.5) * zoom;
            zoom = Mth.clamp(zoom * Math.pow(1.25, -scrollY), Math.min(CLOSEST, farthest()), farthest());
            centreX = x - (mouseX - mapX - mapWidth * 0.5) * zoom;
            centreZ = z - (mouseY - mapY - mapHeight * 0.5) * zoom;
            hold();
            return true;
        }
        if (presetView && overList(mouseX, mouseY)) {
            presetScroll = Mth.clamp(presetScroll - scrollY * ENTRY, 0, Math.max(0, presetHeight - (listBottom - listTop)));
            return true;
        }
        if (overList(mouseX, mouseY)) {
            scroll -= scrollY * ROW;
            arrange();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Keeps the middle of the map within the world. */
    private void hold() {
        if (options.endless()) return;
        double half = options.get(StrathfallOptions.WORLD_SIZE) * 0.5;
        centreX = Mth.clamp(centreX, -half, half);
        centreZ = Mth.clamp(centreZ, -half, half);
    }

    private final class OptionSlider extends AbstractSliderButton {
        private final Option option;

        OptionSlider(Option option, int width) {
            super(0, 0, width, 20, CommonComponents.EMPTY, 0);
            this.option = option;
            read();
        }

        /** Takes the slider's place from the option's value. */
        void read() {
            value = (options.get(option) - option.min()) / (option.max() - option.min());
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            double amount = options.get(option);
            String text = option.whole() ? Long.toString(Math.round(amount)) : String.format(Locale.ROOT, "%.2f", amount);
            if (option == StrathfallOptions.LAND_FRACTION) text = Math.round(amount * 100) + "%";
            setMessage(Component.translatable("terraforged.option." + option.key()).append(": " + text));
        }

        @Override
        protected void applyValue() {
            double before = options.get(option);
            options.set(option, option.min() + value * (option.max() - option.min()));
            if (options.get(option) == before) return;

            if (option == StrathfallOptions.WORLD_SIZE) fit();
            changed();
        }
    }
}
