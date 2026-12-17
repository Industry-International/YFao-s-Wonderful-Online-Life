package org.yfao.mixin;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.yfao.worldgen.ModBiomes;

@Mixin(MultiNoiseBiomeSourceParameterList.class)
abstract class MultiNoiseBiomeSourceParameterListMixin {
    @Shadow
    @Final
    @Mutable
    private Climate.ParameterList<Holder<Biome>> parameters;

    // 仅调整已加载的主世界预设。原版内置注册表初始化时使用未绑定的群系引用。
    @Inject(method = "<init>", at = @At("RETURN"))
    private void wol$addCommentCanyon(
            MultiNoiseBiomeSourceParameterList.Preset preset, HolderGetter<Biome> biomes, CallbackInfo callbackInfo) {
        if (preset != MultiNoiseBiomeSourceParameterList.Preset.OVERWORLD
                || biomes.get(Biomes.ERODED_BADLANDS).filter(Holder.Reference::isBound).isEmpty()) {
            return;
        }

        biomes.get(ModBiomes.COMMENT_CANYON).filter(Holder.Reference::isBound).ifPresent(canyon ->
                this.parameters = new Climate.ParameterList<>(this.parameters.values().stream()
                        .map(entry -> entry.getSecond().is(Biomes.ERODED_BADLANDS)
                                && entry.getFirst().humidity().max() <= Climate.quantizeCoord(-0.35F)
                                ? Pair.<Climate.ParameterPoint, Holder<Biome>>of(entry.getFirst(), canyon)
                                : entry)
                        .toList()));
    }
}
