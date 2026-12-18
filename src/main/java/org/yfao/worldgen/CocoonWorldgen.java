package org.yfao.worldgen;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.yfao.block.QuantumFlowerBlock;
import org.yfao.block.WheatSheafBlock;
import org.yfao.network.SpringSound;
import org.yfao.registry.CocoonSigns;
import org.yfao.wol;

/** 主世界信息茧房与过渡麦野的注册入口。 */
public final class CocoonWorldgen {
    public static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(wol.MODID, "information_cocoon"));
    public static final ResourceKey<Biome> EDGE = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(wol.MODID, "wheatfield_edge"));
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, wol.MODID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, wol.MODID);
    public static final Supplier<SimpleParticleType> QUANTUM_MOTE =
            PARTICLES.register("quantum_mote", () -> new SimpleParticleType(false));
    public static final DeferredBlock<QuantumFlowerBlock> FLOWER = wol.BLOCKS.registerBlock("recommend_me_not",
            QuantumFlowerBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE)
                    .noCollission().noOcclusion().instabreak().sound(SoundType.GRASS)
                    .pushReaction(PushReaction.DESTROY));
    public static final DeferredBlock<DoublePlantBlock> TALL_WHEAT = wol.BLOCKS.registerBlock("tall_wheat",
            DoublePlantBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .noCollission().instabreak().sound(SoundType.CROP).offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY));
    public static final DeferredBlock<WheatSheafBlock> SHEAF = wol.BLOCKS.registerBlock("wheat_sheaf",
            WheatSheafBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .noOcclusion().forceSolidOff().strength(0.4F).sound(SoundType.CROP)
                    .pushReaction(PushReaction.DESTROY));

    private CocoonWorldgen() {}

    /** 判定净区与定位声源共用同一片真实水面，摘花、移栽和转牌都不改变结果。 */
    public static boolean atSpring(ServerLevel level, BlockPos feet) {
        return nearbySpring(level, feet).quiet();
    }

    /** 每五刻最多检查一个已加载区块的 21 列池底，找离脚下最近的水面。 */
    public static SpringSound nearbySpring(ServerLevel level, BlockPos feet) {
        FieldLayout.Row row = new FieldLayout(level.getSeed()).at(feet.getZ());
        int dx = (row.across(feet.getX()) - FieldLayout.SPRING_OFFSET) * row.side();
        int dz = row.along();
        int distance = dx * dx + dz * dz;
        // 水池半径不足 2.5 格，溪声从水边向外传播 8 格。
        if (distance > 11 * 11) return SpringSound.NONE;
        int x = feet.getX() - dx;
        int z = feet.getZ() - dz;
        if (!level.hasChunk(x >> 4, z >> 4)) return SpringSound.NONE;
        BlockPos.MutableBlockPos water = new BlockPos.MutableBlockPos();
        BlockPos nearest = null;
        double best = Double.MAX_VALUE;
        for (int i = -2; i <= 2; i++) {
            for (int k = -2; k <= 2; k++) {
                if (i * i + k * k > FieldLayout.POOL_SQUARED) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + i, z + k) - 1;
                if (Math.abs(feet.getY() - y) > 4) continue;
                water.set(x + i, y, z + k);
                double d = feet.distSqr(water);
                if (d < best && level.getBlockState(water).is(Blocks.WATER) && level.getBiome(water).is(BIOME)) {
                    nearest = water.immutable();
                    best = d;
                }
            }
        }
        return nearest == null ? SpringSound.NONE : new SpringSound(nearest, distance <= FieldLayout.SHORE_SQUARED);
    }

    /** 纸片只夹在高秆麦上半株，永远不占用麦束机关。 */
    public static boolean isWheatTip(BlockState state) {
        return state.is(TALL_WHEAT.get()) && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
    }

    /** 在模组总线上注册田野特征和对应物品。 */
    public static void register(IEventBus bus) {
        wol.ITEMS.register("tall_wheat", () -> new DoubleHighBlockItem(TALL_WHEAT.get(), new Item.Properties()));
        wol.ITEMS.register("wheat_sheaf", () -> new DoubleHighBlockItem(SHEAF.get(), new Item.Properties()));
        wol.ITEMS.register("cocoon_sign", () -> new DoubleHighBlockItem(CocoonSigns.SIGN.get(), new Item.Properties()));
        wol.ITEMS.registerSimpleBlockItem(FLOWER);
        PARTICLES.register(bus);
        FEATURES.register("cocoon_fields", CocoonFieldsFeature::new);
        FEATURES.register(bus);
        CocoonBridges.register(bus);
    }
}
