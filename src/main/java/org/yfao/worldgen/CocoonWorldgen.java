package org.yfao.worldgen;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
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
    static final DeferredBlock<DoublePlantBlock> TALL_WHEAT = wol.BLOCKS.registerBlock("tall_wheat",
            DoublePlantBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .noCollission().instabreak().sound(SoundType.CROP).offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY));
    static final DeferredBlock<WheatSheafBlock> SHEAF = wol.BLOCKS.registerBlock("wheat_sheaf",
            WheatSheafBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .noOcclusion().forceSolidOff().strength(0.4F).sound(SoundType.CROP)
                    .pushReaction(PushReaction.DESTROY));

    private CocoonWorldgen() {}

    /** 纸片只夹在高秆麦上半株，永远不占用麦束机关。 */
    public static boolean isWheatTip(BlockState state) {
        return state.is(TALL_WHEAT.get()) && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
    }

    /** 在模组总线上注册田野特征和对应物品。 */
    public static void register(IEventBus bus) {
        wol.ITEMS.register("tall_wheat", () -> new DoubleHighBlockItem(TALL_WHEAT.get(), new Item.Properties()));
        wol.ITEMS.register("wheat_sheaf", () -> new DoubleHighBlockItem(SHEAF.get(), new Item.Properties()));
        wol.ITEMS.register("cocoon_sign", () -> new DoubleHighBlockItem(CocoonSigns.SIGN.get(), new Item.Properties()));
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
