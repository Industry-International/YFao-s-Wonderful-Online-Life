package org.yfao.worldgen;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.CreativeModeTabs;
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
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.yfao.block.QuantumFlowerBlock;
import org.yfao.block.WheatSheafBlock;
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
    static final DeferredBlock<DoublePlantBlock> TALL_WHEAT = wol.BLOCKS.registerBlock("tall_wheat",
            DoublePlantBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .noCollission().instabreak().sound(SoundType.CROP).offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY));
    static final DeferredBlock<WheatSheafBlock> SHEAF = wol.BLOCKS.registerBlock("wheat_sheaf",
            WheatSheafBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .noOcclusion().forceSolidOff().strength(0.4F).sound(SoundType.CROP)
                    .pushReaction(PushReaction.DESTROY));

    private CocoonWorldgen() {}

    /** 仅在林泉布局内检查本区块浅池的地表水，不依赖木牌状态或现存花朵。 */
    public static boolean atSpring(ServerLevel level, BlockPos feet) {
        FieldLayout.Row row = new FieldLayout(level.getSeed()).at(feet.getZ());
        int dx = (row.across(feet.getX()) - FieldLayout.SPRING_OFFSET) * row.side();
        int dz = row.along();
        if (dx * dx + dz * dz > FieldLayout.SHORE_SQUARED || !level.hasChunkAt(feet)) {
            return false;
        }
        int x = feet.getX() - dx;
        int z = feet.getZ() - dz;
        BlockPos.MutableBlockPos water = new BlockPos.MutableBlockPos();
        // 泉心在区块中央。先试中心列，再试坡地上能留住水的偏心列。
        for (int radius = 0; radius <= 2; radius++) {
            for (int i = -radius; i <= radius; i++) {
                for (int k = -radius; k <= radius; k++) {
                    if (Math.max(Math.abs(i), Math.abs(k)) != radius
                            || i * i + k * k > FieldLayout.POOL_SQUARED) continue;
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + i, z + k) - 1;
                    if (Math.abs(feet.getY() - y) <= 4 && level.getBlockState(water.set(x + i, y, z + k)).is(Blocks.WATER)
                            && level.getBiome(water).is(BIOME)) {
                        return true;
                    }
                }
            }
        }
        return false;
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
        bus.addListener(CocoonWorldgen::addCreative);
        FEATURES.register("cocoon_fields", CocoonFieldsFeature::new);
        FEATURES.register(bus);
    }

    private static void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.NATURAL_BLOCKS) {
            event.accept(TALL_WHEAT.get());
            event.accept(SHEAF.get());
        } else if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(CocoonSigns.SIGN.get());
        }
    }
}
