package org.yfao.worldgen;

import com.mojang.datafixers.util.Pair;
import java.util.function.Consumer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.yfao.wol;
import terrablender.api.Region;
import terrablender.api.RegionType;
import terrablender.api.Regions;

/** 信息茧房只参与主世界的平原类气候，不整体替换原版平原。 */
public final class CocoonWorldgen {
    static final ResourceKey<Biome> BIOME = ResourceKey.create(Registries.BIOME,
            ResourceLocation.fromNamespaceAndPath(wol.MODID, "information_cocoon"));
    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, wol.MODID);
    static final DeferredBlock<DoublePlantBlock> TALL_WHEAT = wol.BLOCKS.registerBlock("tall_wheat",
            DoublePlantBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_YELLOW)
                    .noCollission().instabreak().sound(SoundType.CROP).offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY));

    private CocoonWorldgen() {}

    /** 在模组总线上注册田野特征，在公共初始化时挂接地表气候。 */
    public static void register(IEventBus bus) {
        FEATURES.register("cocoon_fields", CocoonFieldsFeature::new);
        FEATURES.register(bus);
        bus.addListener(CocoonWorldgen::setup);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> Regions.register(new Region(BIOME.location(), RegionType.OVERWORLD, 2) {
            @Override
            public void addBiomes(Registry<Biome> registry, Consumer<Pair<Climate.ParameterPoint, ResourceKey<Biome>>> mapper) {
                addModifiedVanillaOverworldBiomes(mapper, builder -> {
                    builder.replaceBiome(Biomes.PLAINS, BIOME);
                    builder.replaceBiome(Biomes.SUNFLOWER_PLAINS, BIOME);
                });
            }
        }));
    }
}
