package org.yfao.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.yfao.block.EchoRockBlock;
import org.yfao.registry.ModBlocks;

public final class CommentCanyonTerrain {
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState[] STRATA = {
        Blocks.TERRACOTTA.defaultBlockState(),
        Blocks.ORANGE_TERRACOTTA.defaultBlockState(),
        Blocks.TERRACOTTA.defaultBlockState(),
        Blocks.BROWN_TERRACOTTA.defaultBlockState(),
        Blocks.YELLOW_TERRACOTTA.defaultBlockState(),
        Blocks.RED_TERRACOTTA.defaultBlockState()
    };

    private CommentCanyonTerrain() {}

    public static void shape(ChunkAccess chunk, BiomeManager biomes, int seaLevel, long seed) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        // 一条谷线左右各自采样。中心线最多偏移 22 格；只检查可能影响当前区块的谷线。
        int nearest = CanyonProfile.nearestValley(minX + 8, seed);
        int[] shaped = CanyonProfile.hasEchoSite(minZ, seed) ? new int[16] : null;
        for (int valley = nearest - 1; valley <= nearest + 1; valley++) {
            int origin = valley * CanyonProfile.SPACING - Math.floorMod(seed, CanyonProfile.SPACING);
            if (Math.abs(minX + 8 - origin) > CanyonProfile.MAX_WIDTH + 30) {
                continue;
            }
            CanyonProfile west = null;
            CanyonProfile east = null;
            for (int z = minZ; z < minZ + 16; z++) {
                boolean sampled = false;
                int center = 0;
                for (int x = minX; x < minX + 16; x++) {
                    int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                    if (surface <= seaLevel || !isCanyon(biomes, pos, x, surface + 1, z)) {
                        continue;
                    }
                    if (west == null) {
                        west = new CanyonProfile(seed, valley, seaLevel, -1);
                        east = new CanyonProfile(seed, valley, seaLevel, 1);
                    }
                    if (!sampled) {
                        center = west.center(z);
                        west.sample(z);
                        east.sample(z);
                        sampled = true;
                    }
                    int across = x - center;
                    int distance = Math.abs(across);
                    CanyonProfile bank = across < 0 ? west : east;
                    if (distance >= bank.width()) {
                        continue;
                    }
                    int level = bank.level(distance);
                    int target = bank.surface(distance, level, surface);
                    int blend = edgeWeight(biomes, pos, x, surface + 1, z);
                    // 临水低岸逐渐收浅；海面及其以下的原地表保持原样。
                    blend = Math.min(blend, (surface - seaLevel) * 2);
                    target = surface + (target - surface) * blend / 6;
                    target = Math.max(target, chunk.getMinBuildHeight() + 10);
                    if (target == surface && (blend == 0 || level == 0 || distance > bank.width() * 3 / 4)) {
                        continue;
                    }
                    int lower = bank.overhang(distance, level, target);
                    shapeColumn(chunk, pos, x, z, surface, target, lower);
                    if (shaped != null) {
                        shaped[z & 15] |= 1 << (x & 15);
                    }
                }
            }
        }
        if (shaped != null && shaped[7] != 0) {
            placeEchoRocks(chunk, pos, minX, minZ, shaped);
        }
    }

    private static boolean isCanyon(BiomeManager biomes, BlockPos.MutableBlockPos pos, int x, int y, int z) {
        return biomes.getBiome(pos.set(x, y, z)).is(ModBiomes.COMMENT_CANYON);
    }

    private static int edgeWeight(BiomeManager biomes, BlockPos.MutableBlockPos pos, int x, int y, int z) {
        for (int radius = 6; radius > 0; radius--) {
            if (isCanyon(biomes, pos, x - radius, y, z) && isCanyon(biomes, pos, x + radius, y, z)
                    && isCanyon(biomes, pos, x, y, z - radius) && isCanyon(biomes, pos, x, y, z + radius)) {
                return radius;
            }
        }
        return 0;
    }

    private static void shapeColumn(ChunkAccess chunk, BlockPos.MutableBlockPos pos,
                                    int x, int z, int surface, int target, int lower) {
        pos.set(x, surface, z);
        int bottom = Math.min(target - 3, surface + 1);
        if (lower != Integer.MIN_VALUE) {
            bottom = Math.min(bottom, lower - 2);
        }
        // 下切若落在天然洞腔中，向下接到第一层原岩；刻意挖出的岩台净空在此之上。
        while (bottom > chunk.getMinBuildHeight() + 5) {
            BlockState below = chunk.getBlockState(pos.setY(bottom - 1));
            if (!below.isAir() && below.getFluidState().isEmpty()) {
                break;
            }
            bottom--;
        }
        for (int y = Math.max(surface, target); y >= bottom; y--) {
            boolean open = y > target || (y > lower && y <= lower + 3);
            BlockState layer = STRATA[Math.floorMod(Math.floorDiv(y, 3), STRATA.length)];
            chunk.setBlockState(pos.setY(y), open ? AIR : layer, false);
        }
    }

    // 只选择同一区块内三层全部就绪的组合，避免在多层岩台边缘留下孤立的回声岩。
    private static void placeEchoRocks(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int minX, int minZ, int[] shaped) {
        int z = minZ + 7;
        for (int x = minX; x < minX + 16; x++) {
            if ((shaped[7] & (1 << (x & 15))) == 0) {
                continue;
            }
            int top = height(chunk, x, z);
            for (int step = -1; step <= 1; step += 2) {
                int far = x - 3 * step;
                if (far < minX || far > minX + 15
                        || (shaped[13] & (1 << ((x - step) & 15))) == 0 || (shaped[3] & (1 << (far & 15))) == 0
                        || height(chunk, x - step, z + 6) != top - 5
                        || height(chunk, far, z - 4) != top - 10) {
                    continue;
                }
                if (ready(chunk, pos, x, top, z) && ready(chunk, pos, x - step, top - 5, z + 6)
                        && ready(chunk, pos, far, top - 10, z - 4)) {
                    BlockState state = ModBlocks.ECHO_ROCK.get().defaultBlockState()
                            .setValue(EchoRockBlock.FACING, step > 0 ? Direction.EAST : Direction.WEST);
                    chunk.setBlockState(pos.set(x, top + 1, z), state, false);
                    chunk.setBlockState(pos.set(x - step, top - 4, z + 6), state.setValue(EchoRockBlock.REPLY, 1), false);
                    chunk.setBlockState(pos.set(far, top - 9, z - 4), state.setValue(EchoRockBlock.REPLY, 2), false);
                    return;
                }
            }
        }
    }

    private static int height(ChunkAccess chunk, int x, int z) {
        return chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
    }

    private static boolean ready(ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int y, int z) {
        return chunk.getBlockState(pos.set(x, y, z)).is(STRATA[Math.floorMod(Math.floorDiv(y, 3), STRATA.length)].getBlock())
                && chunk.getBlockState(pos.setY(y + 1)).isAir() && chunk.getBlockState(pos.setY(y + 2)).isAir();
    }
}
