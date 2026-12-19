package org.yfao.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/** 在主世界雕刻后、植被放置前，仅处理围观坡地露天的干燥地表。 */
public final class SpectatorSlopeTerrain {
    private SpectatorSlopeTerrain() {}

    public static void shape(ChunkAccess chunk, BiomeManager biomes, int seaLevel, long seed,
                             BiomeSource source, Climate.Sampler sampler) {
        for (var section : chunk.getSections()) {
            if (section.getBiomes().maybeHas(b -> b.is(ModBiomes.SPECTATOR_SLOPES))) {
                shapeLand(chunk, biomes, seaLevel, seed, source, sampler);
                return;
            }
        }
    }

    private static void shapeLand(ChunkAccess chunk, BiomeManager biomes, int seaLevel, long seed,
                                  BiomeSource source, Climate.Sampler sampler) {
        var pos = new BlockPos.MutableBlockPos();
        var chunkPos = chunk.getPos();
        SpectatorSlopes.Footprint footprint = null;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = chunkPos.getMinBlockX() + dx;
                int z = chunkPos.getMinBlockZ() + dz;
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, dx, dz);
                if (y <= seaLevel || !biomes.getBiome(pos.set(x, y + 1, z)).is(ModBiomes.SPECTATOR_SLOPES)
                        || !natural(chunk.getBlockState(pos.setY(y)))) {
                    continue;
                }
                if (footprint == null) {
                    footprint = SpectatorSlopes.footprint(chunkPos.x, chunkPos.z, source, sampler);
                }
                double amount = footprint.depth(dx, dz);
                double patch = noise(x, z, 9, seed);
                double ridge = noise(x, z, 29, seed + 1);
                double channel = Math.max(0, 1 - 5 * Math.abs(noise(x, z, 22, seed + 2)));
                double inner = Math.max(0, amount * 2 - 1);
                int rise = (int) Math.round(amount * (3 + 3 * ridge) - inner * 7 * channel);
                int target = Math.max(seaLevel + 1, y + rise);
                if (inner > 0.5 && target > seaLevel + 1) {
                    target -= Math.floorMod(target, 2);
                }
                double exposed = amount + 0.18 * patch;
                BlockState top = cover(exposed, ridge);
                BlockState base = exposed < 0.3 ? Blocks.DIRT.defaultBlockState()
                        : exposed < 0.65 ? Blocks.RED_SANDSTONE.defaultBlockState() : Blocks.TERRACOTTA.defaultBlockState();
                if (amount < 0.32 && footprint.sand(dx, dz) > 0.35 + patch * 0.3) {
                    top = Blocks.SAND.defaultBlockState();
                    base = Blocks.SANDSTONE.defaultBlockState();
                }
                // 雕刻后的洞口或水面不铺悬空砂层；填高时一直连回原地表。
                int bottom = Math.min(y, target - 2);
                boolean dry = true;
                for (int h = y - 1; h >= bottom; h--) {
                    BlockState at = chunk.getBlockState(pos.setY(h));
                    if (!natural(at) || !at.getFluidState().isEmpty()) {
                        dry = false;
                        break;
                    }
                }
                if (!dry) {
                    continue;
                }
                for (int h = Math.max(y, target); h >= bottom; h--) {
                    BlockState state = h > target ? Blocks.AIR.defaultBlockState() : h == target ? top : base;
                    chunk.setBlockState(pos.setY(h), state, false);
                }
            }
        }
    }

    private static boolean natural(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.STONE) || state.is(Blocks.SAND) || state.is(Blocks.RED_SAND)
                || state.is(Blocks.SANDSTONE) || state.is(Blocks.TERRACOTTA) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.ORANGE_TERRACOTTA);
    }

    private static BlockState cover(double amount, double ridge) {
        if (amount < 0.24) {
            return Blocks.GRASS_BLOCK.defaultBlockState();
        }
        if (amount < 0.41) {
            return (ridge < -0.15 ? Blocks.STONE : Blocks.COARSE_DIRT).defaultBlockState();
        }
        if (amount < 0.68) {
            return (ridge < 0.25 ? Blocks.RED_SAND : Blocks.RED_SANDSTONE).defaultBlockState();
        }
        return (ridge > 0.25 ? Blocks.ORANGE_TERRACOTTA : Blocks.TERRACOTTA).defaultBlockState();
    }

    private static double noise(int x, int z, int scale, long seed) {
        int a = Math.floorDiv(x, scale);
        int b = Math.floorDiv(z, scale);
        int salt = (int) (seed ^ (seed >>> 32));
        return Mth.lerp2(Math.floorMod(x, scale) / (double) scale, Math.floorMod(z, scale) / (double) scale,
                value(a, b, salt), value(a + 1, b, salt), value(a, b + 1, salt), value(a + 1, b + 1, salt));
    }

    private static double value(int x, int z, int salt) {
        return (Mth.getSeed(x, salt, z) & 65535L) / 32767.5 - 1;
    }
}
