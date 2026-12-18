package org.yfao.worldgen;

import java.lang.ref.WeakReference;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

/** 以方块坐标挑选完整的内陆田野。查询只读气候噪声，绝不请求相邻区块。 */
public final class CocoonLandscape {
    private static final int CELL = 1536;
    private static final int EDGE = 128;
    private static final ThreadLocal<Cache> LOCAL = ThreadLocal.withInitial(Cache::new);

    private CocoonLandscape() {}

    // 世界生成与 /locate 的采样器生命周期不同。每线程只留最近一个候选，不持有世界。
    private static final class Cache {
        WeakReference<Climate.Sampler> sampler = new WeakReference<>(null);
        int cellX;
        int cellZ;
        Site site;
    }

    private record Site(int x, int z, int radius) {
        double density(int blockX, int blockZ) {
            // 两条低频曲线错开田界，避免圆形边框；同一位置的群系和植被共用渐变值。
            double dx = blockX - x + 21 * Math.sin(blockZ / 79.0) + 7 * Math.sin(blockZ / 31.0);
            double dz = blockZ - z + 18 * Math.sin(blockX / 85.0) + 6 * Math.sin(blockX / 29.0);
            return Mth.clamp(1 + (radius - Math.sqrt(dx * dx + dz * dz)) / EDGE, 0, 1);
        }
    }

    private static Site choose(Climate.Sampler sampler, int x, int z) {
        var center = new DensityFunction.SinglePointContext(x, 0, z);
        double temperature = sampler.temperature().compute(center);
        // 按种子对应的气候移动中心。核心半径 320–400，外围另留 128 格过渡和海岸缓冲。
        long hash = Mth.getSeed(x, (int) (temperature * 10000), z);
        int cx = x + 4 * ((int) (hash & 63) - 32);
        int cz = z + 4 * ((int) ((hash >>> 6) & 63) - 32);
        int radius = 320 + (int) ((hash >>> 12) % 81);
        var anchor = new DensityFunction.SinglePointContext(cx, 0, cz);
        if (temperature < -0.45 || temperature > 0.65 || sampler.erosion().compute(anchor) < -0.3
                || sampler.continentalness().compute(anchor) < 0.09) {
            return null;
        }
        int reach = (radius + EDGE + 96) & ~3;
        // 原版海岸的大陆性上界是 -0.11；内缩检查整个足迹，狭长半岛直接放弃。
        for (int dz = -reach; dz <= reach; dz += 96) {
            for (int dx = -reach; dx <= reach; dx += 96) {
                if (dx * dx + dz * dz <= reach * reach && sampler.continentalness().compute(
                        new DensityFunction.SinglePointContext(cx + dx, 0, cz + dz)) < -0.065) {
                    return null;
                }
            }
        }
        return new Site(cx, cz, radius);
    }

    static double density(Climate.Sampler sampler, int x, int z) {
        int cellX = Math.floorDiv(x, CELL);
        int cellZ = Math.floorDiv(z, CELL);
        Cache cache = LOCAL.get();
        if (cache.cellX != cellX || cache.cellZ != cellZ || !cache.sampler.refersTo(sampler)) {
            cache.site = choose(sampler, cellX * CELL + CELL / 2, cellZ * CELL + CELL / 2);
            cache.cellX = cellX;
            cache.cellZ = cellZ;
            cache.sampler = new WeakReference<>(sampler);
        }
        return cache.site == null ? 0 : cache.site.density(x, z);
    }

    /** 主世界原有结果优先保留海岸、水系、洞穴及其他模组地貌。 */
    public static Holder<Biome> select(Holder<Biome> original, Climate.Sampler sampler, int x, int z) {
        double amount = density(sampler, x, z);
        if (amount <= 0 || original.unwrapKey().isEmpty() || !original.getKey().location().getNamespace().equals("minecraft")
                || original.is(BiomeTags.IS_OCEAN) || original.is(BiomeTags.IS_BEACH)
                || original.is(BiomeTags.IS_RIVER) || original.is(Biomes.STONY_SHORE)
                || original.is(Biomes.DEEP_DARK) || original.is(Biomes.LUSH_CAVES)
                || original.is(Biomes.DRIPSTONE_CAVES) || original.is(Biomes.MUSHROOM_FIELDS)) {
            return original;
        }
        var lookup = original.unwrapLookup();
        if (lookup == null || sampler.continentalness().compute(new DensityFunction.SinglePointContext(x, 0, z)) < -0.11) {
            return original;
        }
        ResourceKey<Biome> key = amount == 1 ? CocoonWorldgen.BIOME : CocoonWorldgen.EDGE;
        return lookup.getOrThrow(key);
    }
}
