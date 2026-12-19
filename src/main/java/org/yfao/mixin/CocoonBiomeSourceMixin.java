package org.yfao.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.yfao.worldgen.CocoonLandscape;
import org.yfao.worldgen.CocoonWorldgen;
import org.yfao.worldgen.ModBiomes;
import org.yfao.worldgen.SpectatorSlopes;

/** 气候替换无法保证成片宽度。包装原查询以保留 TerraBlender 的选择，并让定位和实际生成一致。 */
@Mixin(MultiNoiseBiomeSource.class)
abstract class CocoonBiomeSourceMixin {
    @Shadow
    public abstract boolean stable(ResourceKey<MultiNoiseBiomeSourceParameterList> preset);

    // TerraBlender 为并行区块复制源时会把预设转成参数列表；复制前记录原始预设。
    @Unique
    private boolean wol$overworld;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void wol$rememberPreset(CallbackInfo callback) {
        wol$overworld = stable(MultiNoiseBiomeSourceParameterLists.OVERWORLD);
    }

    @ModifyReturnValue(method = "collectPossibleBiomes", at = @At("RETURN"))
    private Stream<Holder<Biome>> wol$includeFields(Stream<Holder<Biome>> biomes) {
        if (!wol$overworld) {
            return biomes;
        }
        return biomes.flatMap(biome -> {
            var lookup = biome.unwrapLookup();
            if (biome.is(Biomes.PLAINS) && lookup != null) {
                return Stream.of(biome, lookup.getOrThrow(CocoonWorldgen.BIOME), lookup.getOrThrow(CocoonWorldgen.EDGE));
            }
            if (biome.is(ModBiomes.COMMENT_CANYON) && lookup != null) {
                return Stream.of(biome, lookup.getOrThrow(ModBiomes.SPECTATOR_SLOPES));
            }
            return Stream.of(biome);
        });
    }

    @WrapMethod(method = "getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;")
    private Holder<Biome> wol$inlandFields(int x, int y, int z, Climate.Sampler sampler, Operation<Holder<Biome>> query) {
        Holder<Biome> original = query.call(x, y, z, sampler);
        if (!wol$overworld) {
            return original;
        }
        Holder<Biome> land = CocoonLandscape.select(original, sampler, QuartPos.toBlock(x), QuartPos.toBlock(z));
        return SpectatorSlopes.select(land, sampler, x, z,
                (qx, qy, qz) -> query.call(qx, qy, qz, sampler).is(ModBiomes.COMMENT_CANYON));
    }
}
