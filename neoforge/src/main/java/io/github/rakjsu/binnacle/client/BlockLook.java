package io.github.rakjsu.binnacle.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.rakjsu.binnacle.Binnacle;
import io.github.rakjsu.binnacle.core.Colors;
import io.github.rakjsu.binnacle.core.Names;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.client.model.data.ModelData;

/** What each block is when seen from above, and its colour. Found once per block state and kept. Game thread only. */
final class BlockLook {
    /** What the map does with the block: sees through it, shows it, or counts it as water. */
    static final byte THROUGH = 1, SHOWN = 2, WATER = 3;

    /** @param ready the block model is loaded */
    private record Uncoloured(int id, BlockState state, CompletableFuture<Void> ready) {}

    private final Names blocks, biomes;
    private final Colors colors;
    // by block state; the state number only holds for this connection, so there is one BlockLook per session
    private final byte[] kinds = new byte[Block.BLOCK_STATE_REGISTRY.size()];
    private final int[] ids = new int[kinds.length];
    /** Blocks seen for the first time, waiting for their colour to be taken. */
    private final ArrayDeque<Uncoloured> uncoloured = new ArrayDeque<>();
    private final IntOpenHashSet asked = new IntOpenHashSet();
    private boolean late;
    private final Reference2IntOpenHashMap<Holder<Biome>> biomeIds = new Reference2IntOpenHashMap<>();

    BlockLook(Names blocks, Names biomes, Colors colors) {
        this.blocks = blocks;
        this.biomes = biomes;
        this.colors = colors;
        biomeIds.defaultReturnValue(-1);
    }

    private static int number(BlockState state) { return Block.BLOCK_STATE_REGISTRY.getId(state); }

    byte kind(BlockState state) {
        int n = number(state);
        if (n < 0 || n >= kinds.length) return SHOWN;
        byte k = kinds[n];
        return k != 0 ? k : (kinds[n] = findKind(state));
    }

    private static byte findKind(BlockState state) {
        if (state.isAir()) return THROUGH;
        FluidState fluid = state.getFluidState();
        boolean open;
        try {
            open = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
        } catch (RuntimeException e) {
            open = false;       // a block from another mod that can only answer inside a world
        }
        if (fluid.is(FluidTags.WATER) && open) return WATER;
        // they hold nobody up, but are seen from above
        if (state.getBlock() instanceof LiquidBlock || state.getBlock() instanceof SnowLayerBlock || state.getBlock() instanceof PowderSnowBlock || state.is(BlockTags.LEAVES)) return SHOWN;
        return open || state.getRenderShape() == RenderShape.INVISIBLE ? THROUGH : SHOWN;
    }

    /** The block number. A plant under water counts as its water. */
    int id(BlockState state) {
        int n = number(state);
        if (n < 0 || n >= ids.length) return 0;
        int id = ids[n];
        if (id != 0) return id;
        Block block = kind(state) == WATER ? state.getFluidState().createLegacyBlock().getBlock() : state.getBlock();
        id = blocks.id(BuiltInRegistries.BLOCK.getKey(block).toString());
        if (id != 0 && !colors.knowsBlock(id)) ask(id, block.defaultBlockState());
        return ids[n] = id;
    }

    /**
     * In large modpacks, ModernFix only loads a block model when someone asks, and the asker waits: it once cost 0.7 s in game.
     * Asking in the background is what the game does to build chunks; only the colour math stays up front.
     */
    private void ask(int id, BlockState state) {
        if (!asked.add(id)) return;
        uncoloured.add(new Uncoloured(id, state, CompletableFuture.runAsync(() -> {
            BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            if (top(model, state) == null) model.getParticleIcon(ModelData.EMPTY);
        }, Util.backgroundExecutor())));
    }

    /** Is no requested colour still on the way? */
    boolean settled() { return uncoloured.isEmpty(); }

    /** Has the last colour for what came from disk arrived? Says yes once, and it is time to repaint all. */
    boolean arrived() {
        if (!late || !settled()) return false;
        late = false;
        return true;
    }

    /** Same thing seen from above? Leaves that track trunk distance and growing kelp change state all the time. */
    boolean same(BlockState a, BlockState b) { return kind(a) == kind(b) && (kind(a) == THROUGH || id(a) == id(b)); }

    /** Takes the colour of new blocks until the deadline. Each is cheap, but joining a world brings dozens at once. @return whether it is done */
    boolean colourUntil(long until) {
        while (!uncoloured.isEmpty()) {
            if (System.nanoTime() >= until) return false;
            if (!uncoloured.peek().ready.isDone()) return false;        // if it failed, the colour math fails the same way and uses the game map colour
            Uncoloured next = uncoloured.poll();
            if (!colors.knowsBlock(next.id)) colour(colors, next.id, next.state);
        }
        return true;
    }

    /** Asks colours for what came from disk and is not seen yet this session. {@link #arrived} says when all are in. */
    void colourMissing(Registry<Biome> known, long until) {
        for (var it = colors.missing.iterator(); it.hasNext() && System.nanoTime() < until; late = true) {
            int id = it.next();
            it.remove();
            ResourceLocation name = ResourceLocation.tryParse(id > 0 ? blocks.name(id) : biomes.name(-id));
            if (id > 0) {
                Block block = name == null ? null : BuiltInRegistries.BLOCK.getOptional(name).orElse(null);
                if (block == null) colors.block(id, 0x7f7f7f, Colors.PLAIN);     // its mod was removed
                else if (!colors.knowsBlock(id)) ask(id, block.defaultBlockState());
            } else tone(-id, name == null ? null : known.get(name));
        }
    }

    private void tone(int id, Biome b) {
        if (b == null) colors.biome(id, 0x91bd59, 0x77ab2f, 0x3f76e4);
        else colors.biome(id, b.getGrassColor(0, 0), b.getFoliageColor(), b.getWaterColor());
    }

    int biome(Holder<Biome> biome) {
        int id = biomeIds.getInt(biome);
        if (id >= 0) return id;
        id = biome.unwrapKey().map(k -> biomes.id(k.location().toString())).orElse(0);
        if (id != 0 && !colors.knowsBiome(id)) tone(id, biome.value());
        biomeIds.put(biome, id);
        return id;
    }

    /** Textures changed: each colour is taken again on the next read. */
    void forget() {
        java.util.Arrays.fill(ids, 0);
        asked.clear();
        biomeIds.clear();
    }

    /** On the loading screen: the first colour loads half the game behind it, which would be a freeze in world. */
    static void warmUp(Names blocks, Names biomes, Colors colors) {
        BlockLook look = new BlockLook(blocks, biomes, colors);
        for (Block b : List.of(Blocks.STONE, Blocks.GRASS_BLOCK, Blocks.OAK_LEAVES, Blocks.WATER, Blocks.LAVA, Blocks.SAND, Blocks.SNOW, Blocks.OAK_LOG)) {
            look.id(b.defaultBlockState());
            colour(colors, blocks.id(BuiltInRegistries.BLOCK.getKey(b).toString()), b.defaultBlockState());
        }
    }

    private static void colour(Colors colors, int id, BlockState state) {
        try {
            Probe probe = new Probe(state);
            int rgb, tone = -1;
            if (state.getBlock() instanceof LiquidBlock) {
                FluidState fluid = state.getFluidState();
                IClientFluidTypeExtensions look = IClientFluidTypeExtensions.of(fluid);
                rgb = average(Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(look.getStillTexture(fluid, probe, BlockPos.ZERO)));
                tone = look.getTintColor(fluid, probe, BlockPos.ZERO);
            } else {
                BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
                BakedQuad top = top(model, state);
                rgb = average(top == null ? model.getParticleIcon(ModelData.EMPTY) : top.getSprite());
                if (top != null && top.isTinted()) tone = Minecraft.getInstance().getBlockColors().getColor(state, probe, BlockPos.ZERO, top.getTintIndex());
            }
            byte tint = probe.asked == null ? Colors.PLAIN : probe.asked == BiomeColors.WATER_COLOR_RESOLVER ? Colors.WATER : probe.asked == BiomeColors.FOLIAGE_COLOR_RESOLVER ? Colors.FOLIAGE : Colors.GRASS;
            if (tint == Colors.PLAIN && (tone & 0xffffff) != 0xffffff) rgb = times(rgb, tone);
            colors.block(id, rgb, tint);
        } catch (RuntimeException e) {
            Binnacle.LOG.debug("no colour for {}", state, e);
            colors.block(id, state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col, Colors.PLAIN);
        }
    }

    private static BakedQuad top(BakedModel model, BlockState state) {
        RandomSource random = RandomSource.create(42);
        List<BakedQuad> up = model.getQuads(state, Direction.UP, random, ModelData.EMPTY, null);
        if (!up.isEmpty()) return up.getFirst();
        for (BakedQuad q : model.getQuads(state, null, random, ModelData.EMPTY, null)) if (q.getDirection() == Direction.UP) return q;
        return null;
    }

    private static int times(int a, int b) {
        return (a >> 16 & 255) * (b >> 16 & 255) / 255 << 16 | (a >> 8 & 255) * (b >> 8 & 255) / 255 << 8 | (a & 255) * (b & 255) / 255;
    }

    /** The average colour of the first frame; for a large texture, a 32 x 32 sample is enough. */
    private static int average(TextureAtlasSprite sprite) {
        NativeImage image = sprite.contents().getOriginalImage();
        int w = sprite.contents().width(), h = sprite.contents().height(), stepX = Math.max(1, w / 32), stepY = Math.max(1, h / 32);
        long r = 0, g = 0, b = 0, a = 0;
        for (int y = 0; y < h; y += stepY) for (int x = 0; x < w; x += stepX) {
            int p = image.getPixelRGBA(x, y), alpha = p >>> 24;
            r += (long) (p & 255) * alpha;
            g += (long) (p >> 8 & 255) * alpha;
            b += (long) (p >> 16 & 255) * alpha;
            a += alpha;
        }
        return a == 0 ? 0x7f7f7f : (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
    }

    /** A fake world that only notes which biome colour the block asked for. */
    private static final class Probe implements BlockAndTintGetter {
        private static final LevelLightEngine DARK = new LevelLightEngine(new LightChunkGetter() {
            @Override public LightChunk getChunkForLighting(int x, int z) { return null; }
            @Override public BlockGetter getLevel() { return EmptyBlockGetter.INSTANCE; }
        }, false, false);

        private final BlockState state;
        ColorResolver asked;

        Probe(BlockState state) { this.state = state; }

        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            asked = resolver;
            return -1;
        }

        @Override public float getShade(Direction side, boolean shade) { return 1; }
        @Override public LevelLightEngine getLightEngine() { return DARK; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return state; }
        @Override public FluidState getFluidState(BlockPos pos) { return state.getFluidState(); }
        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
    }
}
