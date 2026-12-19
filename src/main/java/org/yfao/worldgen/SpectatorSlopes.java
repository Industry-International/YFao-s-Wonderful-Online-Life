package org.yfao.worldgen;

import java.lang.ref.WeakReference;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

/** 用原始峡谷轮廓生成陆地过渡带。网格单位为区块，查询不加载相邻区块。 */
public final class SpectatorSlopes {
    static final int SAMPLE_Y = QuartPos.fromBlock(100);
    private static final int RADIUS = 6;
    private static final int LIMIT = (RADIUS + 1) * (RADIUS + 1);
    private static final ThreadLocal<Grid> LOCAL = ThreadLocal.withInitial(Grid::new);

    private SpectatorSlopes() {}

    @FunctionalInterface
    public interface CanyonProbe {
        boolean isCanyon(int quartX, int quartY, int quartZ);
    }

    // 只在可能接壤恶地的原版陆地展开。水系、洞穴、麦田、峡谷核心和其他模组优先。
    private static boolean eligible(Holder<Biome> biome) {
        return biome.is(Biomes.DESERT) || biome.is(Biomes.BADLANDS) || biome.is(Biomes.WOODED_BADLANDS)
                || biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.SAVANNA) || biome.is(Biomes.SAVANNA_PLATEAU)
                || biome.is(Biomes.WINDSWEPT_SAVANNA) || biome.is(Biomes.PLAINS) || biome.is(Biomes.SUNFLOWER_PLAINS)
                || biome.is(Biomes.SPARSE_JUNGLE) || biome.is(Biomes.JUNGLE) || biome.is(Biomes.FOREST);
    }

    /** 生物群系查询使用四分之一方块坐标；probe 必须调用包装前的原始查询，避免自身递归。 */
    public static Holder<Biome> select(Holder<Biome> original, Climate.Sampler sampler,
                                       int x, int z, CanyonProbe probe) {
        if (!eligible(original)) {
            return original;
        }
        // 峡谷源自炎热干燥的风蚀恶地。给边界留出气候余量，跳过远处的温凉、潮湿地区。
        var point = new DensityFunction.SinglePointContext(QuartPos.toBlock(x), 0, QuartPos.toBlock(z));
        if (sampler.temperature().compute(point) < 0.2 || sampler.humidity().compute(point) > 0.05) {
            return original;
        }
        Grid grid = LOCAL.get();
        if (!grid.sampler.refersTo(sampler)) {
            grid.reset(sampler);
        }
        int cx = Math.floorDiv(x, 4);
        int cz = Math.floorDiv(z, 4);
        double distance = Mth.lerp2((x & 3) / 4.0, (z & 3) / 4.0,
                grid.distance(cx, cz, probe), grid.distance(cx + 1, cz, probe),
                grid.distance(cx, cz + 1, probe), grid.distance(cx + 1, cz + 1, probe));
        if (distance >= RADIUS || original.unwrapLookup() == null) {
            return original;
        }
        return original.unwrapLookup().getOrThrow(ModBiomes.SPECTATOR_SLOPES);
    }

    record Footprint(double[] canyon, double[] desert) {
        private static double influence(double[] corners, int x, int z, int reach) {
            double distance = Mth.lerp2(x / 16.0, z / 16.0, corners[0], corners[1], corners[2], corners[3]);
            return Mth.clamp(1 - distance / reach, 0, 1);
        }

        double depth(int x, int z) {
            return influence(canyon, x, z, RADIUS);
        }

        double sand(int x, int z) {
            return influence(desert, x, z, 2);
        }
    }

    // 每区块只采样一次网格，四个角点共用结果。沙漠入口比草原入口多保留一段沙地。
    static Footprint footprint(int cx, int cz, BiomeSource source, Climate.Sampler sampler) {
        double[] canyon = {LIMIT, LIMIT, LIMIT, LIMIT};
        double[] desert = {LIMIT, LIMIT, LIMIT, LIMIT};
        for (int dz = -RADIUS; dz <= RADIUS + 1; dz++) {
            for (int dx = -RADIUS; dx <= RADIUS + 1; dx++) {
                var biome = source.getNoiseBiome((cx + dx) * 4, SAMPLE_Y, (cz + dz) * 4, sampler);
                double[] distances;
                if (biome.is(ModBiomes.COMMENT_CANYON)) {
                    distances = canyon;
                } else if (biome.is(Biomes.DESERT)) {
                    distances = desert;
                } else {
                    continue;
                }
                for (int i = 0; i < 4; i++) {
                    int x = dx - (i & 1);
                    int z = dz - (i >> 1);
                    distances[i] = Math.min(distances[i], x * x + z * z);
                }
            }
        }
        for (int i = 0; i < 4; i++) {
            canyon[i] = Math.sqrt(canyon[i]);
            desert[i] = Math.sqrt(desert[i]);
        }
        return new Footprint(canyon, desert);
    }

    // 每线程固定大小，按采样器身份失效。不保存查询闭包、群系持有者或世界引用。
    private static final class Grid {
        private static final int SIZE = 64;
        private final long[] keys = new long[SIZE * SIZE];
        private final byte[] kinds = new byte[SIZE * SIZE];
        private final byte[] squared = new byte[SIZE * SIZE];
        private WeakReference<Climate.Sampler> sampler = new WeakReference<>(null);

        void reset(Climate.Sampler current) {
            java.util.Arrays.fill(kinds, (byte) 0);
            sampler = new WeakReference<>(current);
        }

        private int index(int x, int z, CanyonProbe probe) {
            int i = (x & (SIZE - 1)) + SIZE * (z & (SIZE - 1));
            long key = ((long) x << 32) | (z & 0xffffffffL);
            if (kinds[i] == 0 || keys[i] != key) {
                kinds[i] = probe.isCanyon(x * 4, SAMPLE_Y, z * 4) ? (byte) 1 : (byte) 2;
                keys[i] = key;
                squared[i] = -1;
            }
            return i;
        }

        double distance(int x, int z, CanyonProbe probe) {
            int i = index(x, z, probe);
            if (squared[i] < 0) {
                int best = LIMIT;
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                        int d = dx * dx + dz * dz;
                        if (d < best && kinds[index(x + dx, z + dz, probe)] == 1) {
                            best = d;
                        }
                    }
                }
                squared[i] = (byte) best;
            }
            return Math.sqrt(squared[i]);
        }
    }
}
