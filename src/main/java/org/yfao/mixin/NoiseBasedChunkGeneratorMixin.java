package org.yfao.mixin;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.yfao.worldgen.CommentCanyonTerrain;
import org.yfao.worldgen.SpectatorSlopeTerrain;

@Mixin(NoiseBasedChunkGenerator.class)
abstract class NoiseBasedChunkGeneratorMixin {
    // 在原版雕刻完成后、地物放置前整形，使洞穴不会切断缓坡，地物仍按新地表高度放置。
    // 此注入仅处理主世界目标群系中的新生成区块。其他在同一阶段修改地表的模组会受执行顺序影响。
    @Inject(method = "applyCarvers", at = @At("RETURN"))
    private void wol$shapeCommentCanyon(
            WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
            StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step, CallbackInfo callback) {
        if (region.getLevel().dimension() == net.minecraft.world.level.Level.OVERWORLD
                && step == GenerationStep.Carving.AIR) {
            NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) (Object) this;
            CommentCanyonTerrain.shape(chunk, biomes, generator.getSeaLevel(), seed);
            // 远处的轮廓直接问群系源。通过区域获取远处区块会与正在生成的区块互相等待。
            SpectatorSlopeTerrain.shape(chunk, biomes, generator.getSeaLevel(), seed,
                    generator.getBiomeSource(), random.sampler());
        }
    }
}
