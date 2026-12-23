package com.terraforged.mod.compat.voxy;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * A patch of ground that belongs to no world, for the game's own trees and plants to be grown on and looked at.
 * A feature placed here finds turf over soil over stone, one biome everywhere and open air above, and what it sets
 * is kept only here. Nothing reaches the world the patch was made beside, which is asked only for what does not
 * change: its registries, its height and the like.
 *
 * <p>It may instead be laid as a stretch of the world's own ground, as far ground holds it ({@link Land}), for
 * trees to be grown where the game will grow them and find what they would find there.
 */
public final class FarScratch implements WorldGenLevel {
    /** Y of the turf. What a feature sets above it is what it grew. */
    static final int GROUND = 63;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();

    /** The ground of a stretch of the world, the patch's in place of its own level turf. */
    interface Land {
        /** Y of the highest block of the ground. */
        int ground(int x, int z);

        /** Y of the highest block of water over the ground, or below the ground where there is none. */
        int water(int x, int z);

        /** The highest block of the ground, as it stands when the game sets out its plants. */
        BlockState top(int x, int z);

        Holder<Biome> biome(int x, int y, int z);
    }

    /** Columns across the stretch of land held block by block, and blocks up from its lowest ground less a margin. */
    static final int SPAN = 32;
    private static final int TALL = 128;
    private static final int DEEP = 16;

    private final ServerLevel world;
    private Holder<Biome> biome;
    private BlockState turf;
    private Land land;
    private final BiomeManager biomes;
    private final RandomSource random = RandomSource.create(7919L);
    /** What was set, on level ground, and on land where it lies outside the stretch held block by block. */
    final Long2ObjectOpenHashMap<BlockState> set = new Long2ObjectOpenHashMap<>();
    /** Where blocks were first set since the patch was last cleared, in the order they were. */
    final LongArrayList changed = new LongArrayList();
    private final Long2IntOpenHashMap tops = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<ChunkAccess> chunks = new Long2ObjectOpenHashMap<>();

    // On land: a stretch of it held block by block, the lowest corner of which is (fromX, fromY, fromZ).
    private int fromX;
    private int fromY;
    private int fromZ;
    private final BlockState[] placed = new BlockState[SPAN * SPAN * TALL];
    private final int[] ground = new int[SPAN * SPAN];
    private final int[] water = new int[SPAN * SPAN];
    private final BlockState[] top = new BlockState[SPAN * SPAN];
    /** The height over each column of the stretch of anything set, of what blocks movement, and of that but leaves. */
    private final int[] anyTop = new int[SPAN * SPAN];
    private final int[] solidTop = new int[SPAN * SPAN];
    private final int[] trunkTop = new int[SPAN * SPAN];

    FarScratch(ServerLevel world, Holder<Biome> biome, BlockState turf) {
        this.world = world;
        this.biome = biome;
        this.turf = turf;
        this.biomes = new BiomeManager(this, 0L);
        this.tops.defaultReturnValue(GROUND + 1);
    }

    /** Makes the patch bare ground again, of another biome and turf. */
    void clear(Holder<Biome> biome, BlockState turf) {
        clear();
        this.biome = biome;
        this.turf = turf;
        this.land = null;
    }

    /**
     * Makes the patch bare land again, laid as a stretch of the world's ground, of which the columns from block
     * ({@code x}, {@code z}) are held block by block for {@link #SPAN} each way: what is grown there is quickest.
     */
    void clear(Land land, int x, int z) {
        clear();
        this.land = land;
        fromX = x;
        fromZ = z;
        int lowest = Integer.MAX_VALUE;
        for (int dz = 0; dz < SPAN; dz++) {
            for (int dx = 0; dx < SPAN; dx++) {
                int column = dz * SPAN + dx;
                ground[column] = land.ground(x + dx, z + dz);
                water[column] = land.water(x + dx, z + dz);
                top[column] = null;
                anyTop[column] = Integer.MIN_VALUE;
                solidTop[column] = Integer.MIN_VALUE;
                trunkTop[column] = Integer.MIN_VALUE;
                lowest = Math.min(lowest, ground[column]);
            }
        }
        fromY = lowest - DEEP;
    }

    /** Makes the patch bare ground again. */
    void clear() {
        if (land != null) {
            for (int i = 0; i < changed.size(); i++) {
                int at = cell(changed.getLong(i));
                if (at >= 0) placed[at] = null;
            }
        }
        set.clear();
        tops.clear();
        changed.clear();
        // Those a feature asked for are only somewhere for it to leave its notes, and costly to make afresh.
        if (chunks.size() > 64) chunks.clear();
    }

    /** Where on land a block is held in {@link #placed}, or -1 where it lies outside the stretch held so. */
    private int cell(int x, int y, int z) {
        int dx = x - fromX, dy = y - fromY, dz = z - fromZ;
        if (dx < 0 || dz < 0 || dy < 0 || dx >= SPAN || dz >= SPAN || dy >= TALL) return -1;
        return (dy * SPAN + dz) * SPAN + dx;
    }

    private int cell(long pos) {
        return cell(BlockPos.getX(pos), BlockPos.getY(pos), BlockPos.getZ(pos));
    }

    /** Where a column of the stretch of land is in its arrays, or -1 where it lies outside. */
    private int column(int x, int z) {
        int dx = x - fromX, dz = z - fromZ;
        return dx < 0 || dz < 0 || dx >= SPAN || dz >= SPAN ? -1 : dz * SPAN + dx;
    }

    /** What was set at a block, or null where nothing was. */
    BlockState placed(long pos) {
        if (land != null) {
            int at = cell(pos);
            if (at >= 0) return placed[at];
        }
        return set.get(pos);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int y = pos.getY();
        if (y < getMinY() || y >= (getMaxY() + 1)) return Blocks.VOID_AIR.defaultBlockState();

        if (land != null) {
            int x = pos.getX(), z = pos.getZ();
            int at = cell(x, y, z);
            var state = at >= 0 ? placed[at] : set.get(pos.asLong());
            if (state != null) return state;

            int column = column(x, z);
            int ground = column >= 0 ? this.ground[column] : land.ground(x, z);
            if (y > ground) return y <= (column >= 0 ? water[column] : land.water(x, z)) ? WATER : AIR;
            if (y != ground) return y > ground - 4 ? DIRT : STONE;
            if (column < 0) return land.top(x, z);

            var known = top[column];
            if (known == null) top[column] = known = land.top(x, z);
            return known;
        }

        var state = set.get(pos.asLong());
        if (state != null) return state;
        return y > GROUND ? AIR : y == GROUND ? turf : y > GROUND - 4 ? DIRT : STONE;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursion) {
        int y = pos.getY();
        if (y < getMinY() || y >= (getMaxY() + 1)) return false;

        if (land != null) {
            int x = pos.getX(), z = pos.getZ();
            int at = cell(x, y, z);
            boolean first;
            if (at >= 0) {
                first = placed[at] == null;
                placed[at] = state;
            } else {
                first = set.put(pos.asLong(), state) == null;
            }
            if (first) changed.add(pos.asLong());

            int column = column(x, z);
            if (column >= 0 && !state.isAir()) {
                anyTop[column] = Math.max(anyTop[column], y + 1);
                if (state.blocksMotion()) {
                    solidTop[column] = Math.max(solidTop[column], y + 1);
                    if (!(state.getBlock() instanceof LeavesBlock)) trunkTop[column] = Math.max(trunkTop[column], y + 1);
                }
            }
            return true;
        }

        set.put(pos.asLong(), state);
        if (!state.isAir()) {
            long column = ChunkPos.asLong(pos.getX(), pos.getZ());
            if (y + 1 > tops.get(column)) tops.put(column, y + 1);
        }
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean moving) {
        return setBlock(pos, AIR, 3, 512);
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean drop, Entity entity, int recursion) {
        return setBlock(pos, AIR, 3, recursion);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> test) {
        return test.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> test) {
        return test.test(getFluidState(pos));
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public <T extends BlockEntity> Optional<T> getBlockEntity(BlockPos pos, BlockEntityType<T> type) {
        return Optional.empty();
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        // The heights of the ground the chunk was made with stay as they were; the others rise with what is set,
        // as the game's do while it sets out a chunk's plants. Beyond the stretch held block by block, nothing set
        // is counted.
        if (land != null) {
            int column = column(x, z);
            int ground = column >= 0 ? this.ground[column] : land.ground(x, z);
            int surface = Math.max(ground, column >= 0 ? water[column] : land.water(x, z)) + 1;
            return switch (type) {
                case OCEAN_FLOOR_WG -> ground + 1;
                case WORLD_SURFACE_WG -> surface;
                case WORLD_SURFACE -> column >= 0 ? Math.max(surface, anyTop[column]) : surface;
                case MOTION_BLOCKING -> column >= 0 ? Math.max(surface, solidTop[column]) : surface;
                case MOTION_BLOCKING_NO_LEAVES -> column >= 0 ? Math.max(surface, trunkTop[column]) : surface;
                case OCEAN_FLOOR -> column >= 0 ? Math.max(ground + 1, solidTop[column]) : ground + 1;
            };
        }
        return tops.get(ChunkPos.asLong(x, z));
    }

    @Override
    public BlockPos getHeightmapPos(Heightmap.Types type, BlockPos pos) {
        return new BlockPos(pos.getX(), getHeight(type, pos.getX(), pos.getZ()), pos.getZ());
    }

    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean required) {
        long key = ChunkPos.asLong(x, z);
        var chunk = chunks.get(key);
        if (chunk == null) {
            // Only somewhere for a feature to leave its notes: the blocks are kept by the patch itself.
            chunk = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, this, PalettedContainerFactory.create(registryAccess()), null);
            chunks.put(key, chunk);
        }
        return chunk;
    }

    @Override
    public boolean hasChunk(int x, int z) {
        return true;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return land != null ? land.biome(x << 2, y << 2, z << 2) : biome;
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z) {
        return land != null ? land.biome(x << 2, y << 2, z << 2) : biome;
    }

    @Override
    public Holder<Biome> getBiome(BlockPos pos) {
        return land != null ? land.biome(pos.getX(), pos.getY(), pos.getZ()) : biome;
    }

    @Override
    public BiomeManager getBiomeManager() {
        return biomes;
    }

    @Override
    public int getHeight() {
        return world.getHeight();
    }

    @Override
    public int getMinY() {
        return world.getMinY();
    }

    @Override
    public EnvironmentAttributeReader environmentAttributes() {
        return EnvironmentAttributeReader.EMPTY;
    }

    @Override
    public int getSeaLevel() {
        return GROUND - 8;
    }

    @Override
    public long getSeed() {
        return world.getSeed();
    }

    @Override
    public ServerLevel getLevel() {
        return world;
    }

    @Override
    public MinecraftServer getServer() {
        return world.getServer();
    }

    @Override
    public RegistryAccess registryAccess() {
        return world.registryAccess();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return world.enabledFeatures();
    }

    @Override
    public DimensionType dimensionType() {
        return world.dimensionType();
    }

    @Override
    public LevelData getLevelData() {
        return world.getLevelData();
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        return world.getCurrentDifficultyAt(pos);
    }

    @Override
    public ChunkSource getChunkSource() {
        return world.getChunkSource();
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return world.getLightEngine();
    }

    @Override
    public WorldBorder getWorldBorder() {
        return world.getWorldBorder();
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public long nextSubTickCount() {
        return 0L;
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return pos.getY() > surface(pos) ? 15 : 0;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return pos.getY() > surface(pos) ? 15 : 0;
    }

    private int surface(BlockPos pos) {
        return land != null ? land.ground(pos.getX(), pos.getZ()) : GROUND;
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return 1F;
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return -1;
    }

    @Override
    public List<Entity> getEntities(Entity except, AABB box, Predicate<? super Entity> test) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB box, Predicate<? super T> test) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    @Override
    public List<VoxelShape> getEntityCollisions(Entity entity, AABB box) {
        return List.of();
    }

    @Override
    public BlockGetter getChunkForCollisions(int x, int z) {
        return this;
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        return false;
    }

    @Override
    public void playSound(Entity player, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {}

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {}

    @Override
    public void levelEvent(Entity player, int type, BlockPos pos, int data) {}

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 at, GameEvent.Context context) {}
}
