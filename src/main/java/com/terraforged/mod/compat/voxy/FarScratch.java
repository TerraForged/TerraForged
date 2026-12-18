package com.terraforged.mod.compat.voxy;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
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
 * A patch of level ground that belongs to no world, for the game's own trees and plants to be grown on and looked at.
 * A feature placed here finds turf over soil over stone, one biome everywhere and open air above, and what it sets
 * is kept only here. Nothing reaches the world the patch was made beside, which is asked only for what does not
 * change: its registries, its height and the like.
 */
final class FarScratch implements WorldGenLevel {
    /** Y of the turf. What a feature sets above it is what it grew. */
    static final int GROUND = 63;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();

    private final ServerLevel world;
    private final Holder<Biome> biome;
    private final BlockState turf;
    private final BiomeManager biomes;
    private final RandomSource random = RandomSource.create(7919L);
    final Long2ObjectOpenHashMap<BlockState> set = new Long2ObjectOpenHashMap<>();
    private final Long2IntOpenHashMap tops = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<ChunkAccess> chunks = new Long2ObjectOpenHashMap<>();

    FarScratch(ServerLevel world, Holder<Biome> biome, BlockState turf) {
        this.world = world;
        this.biome = biome;
        this.turf = turf;
        this.biomes = new BiomeManager(this, 0L);
        this.tops.defaultReturnValue(GROUND + 1);
    }

    /** Makes the patch bare ground again. */
    void clear() {
        set.clear();
        tops.clear();
        chunks.clear();
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        int y = pos.getY();
        if (y < getMinBuildHeight() || y >= getMaxBuildHeight()) return Blocks.VOID_AIR.defaultBlockState();

        var state = set.get(pos.asLong());
        if (state != null) return state;

        return y > GROUND ? AIR : y == GROUND ? turf : y > GROUND - 4 ? DIRT : STONE;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursion) {
        int y = pos.getY();
        if (y < getMinBuildHeight() || y >= getMaxBuildHeight()) return false;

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
            chunk = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, this, registryAccess().registryOrThrow(Registries.BIOME), null);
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
        return biome;
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z) {
        return biome;
    }

    @Override
    public Holder<Biome> getBiome(BlockPos pos) {
        return biome;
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
    public int getMinBuildHeight() {
        return world.getMinBuildHeight();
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
    public long dayTime() {
        return 6000L;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return pos.getY() > GROUND ? 15 : 0;
    }

    @Override
    public int getBrightness(net.minecraft.world.level.LightLayer layer, BlockPos pos) {
        return pos.getY() > GROUND ? 15 : 0;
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
    public net.minecraft.world.level.BlockGetter getChunkForCollisions(int x, int z) {
        return this;
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        return false;
    }

    @Override
    public void playSound(Player player, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {}

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {}

    @Override
    public void levelEvent(Player player, int type, BlockPos pos, int data) {}

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 at, GameEvent.Context context) {}
}
