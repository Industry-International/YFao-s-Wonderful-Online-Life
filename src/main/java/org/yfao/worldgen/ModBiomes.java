package org.yfao.worldgen;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import org.yfao.wol;

public final class ModBiomes {
    public static final ResourceKey<Biome> COMMENT_CANYON = ResourceKey.create(
            Registries.BIOME, ResourceLocation.fromNamespaceAndPath(wol.MODID, "comment_canyon"));
    public static final ResourceKey<Biome> SPECTATOR_SLOPES = ResourceKey.create(
            Registries.BIOME, ResourceLocation.fromNamespaceAndPath(wol.MODID, "spectator_slopes"));

    private ModBiomes() {
    }
}
