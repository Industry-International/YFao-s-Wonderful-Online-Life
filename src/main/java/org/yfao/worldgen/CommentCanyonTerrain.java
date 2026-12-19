package org.yfao.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import org.yfao.block.EchoRockBlock;
import org.yfao.registry.ModBlocks;

public final class CommentCanyonTerrain {
    private static final int VALLEY_SPACING = 80;
    private static final int STACK_SPACING = 48;
    private static final int FLOOR_HALF_WIDTH = 5;
    private static final int MAX_DEPTH = 36;
    private static final int LEVEL_HEIGHT = 5;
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
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int floor = seaLevel + 5;
        int offset = Math.floorMod(seed, VALLEY_SPACING);

        int[] decks = new int[3];
        for (int z = minZ; z < minZ + 16; z++) {
            for (int x = minX; x < minX + 16; x++) {
                int across = centeredOffset(x + offset, VALLEY_SPACING);
                int distance = Math.abs(across);
                if (distance > 23) {
                    continue;
                }
                int surface = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                if (surface <= seaLevel || !biomes.getBiome(pos.set(x, surface + 1, z)).is(ModBiomes.COMMENT_CANYON)) {
                    continue;
                }

                int along = centeredOffset(z + offset + (across < 0 ? 10 : 0), STACK_SPACING);
                int relief = Math.max(0, distance - FLOOR_HALF_WIDTH);
                int wall = Math.min(22, relief * 3);
                if (distance > 16 && distance <= 22) {
                    // 只让外围岩脊缓慢起伏，内侧步道和回声岩坐标固定。
                    int profile = (int) (seed ^ (seed >>> 32)) + Math.floorDiv(x + offset + 40, VALLEY_SPACING) * 31;
                    int variation = Math.round(4 * rockEdge(z, 18, profile + Integer.signum(across)) - 2);
                    wall += Mth.clamp(variation, 16 - distance, distance - 16);
                }
                int target = Math.max(floor + wall, surface - MAX_DEPTH);
                if (distance <= FLOOR_HALF_WIDTH) {
                    target = Math.min(target, surface);
                } else {
                    // 只在已有高地附近补足岩壁，上限随原地表降低，避免从低地拔出等高岩墙。
                    target = Math.min(target, surface + Math.min(9, Math.max(0, surface - floor)));
                }
                if (target != surface) {
                    int blend = Math.min(4, 24 - distance);
                    // 用世界坐标探测四周的群系，在过渡带分级收敛，不访问邻区块的地表。
                    for (int radius = blend; radius > 0; radius--) {
                        if (isCanyonCross(biomes, pos, x, surface + 1, z, radius)) {
                            break;
                        }
                        blend = radius - 1;
                    }
                    target = surface + (target - surface) * blend / 4;
                }
                if (target == surface && (target < floor || distance > 15)) {
                    continue;
                }
                shapeColumn(chunk, pos, x, z, surface, target, floor, distance, along, offset, decks);
                placeEchoRock(chunk, pos, floor, distance, along, across);
            }
        }
    }

    private static void placeEchoRock(
            ChunkAccess chunk, BlockPos.MutableBlockPos pos, int floor, int distance, int along, int across) {
        int reply;
        if (distance == 14 && along == -8) {
            reply = 0;
        } else if (distance == 13 && along == -2) {
            reply = 1;
        } else if (distance == 11 && along == -12) {
            reply = 2;
        } else {
            return;
        }
        int deck = floor + (3 - reply) * LEVEL_HEIGHT;
        if (!chunk.getBlockState(pos.setY(deck)).is(STRATA[Math.floorMod(Math.floorDiv(deck, 3), STRATA.length)].getBlock())
                || !chunk.getBlockState(pos.setY(deck + 1)).isAir()
                || !chunk.getBlockState(pos.setY(deck + 2)).isAir()) {
            return;
        }
        chunk.setBlockState(pos.setY(deck + 1), ModBlocks.ECHO_ROCK.get().defaultBlockState()
                .setValue(EchoRockBlock.REPLY, reply)
                .setValue(EchoRockBlock.FACING, across > 0 ? Direction.EAST : Direction.WEST), false);
    }

    private static boolean isCanyonCross(
            BiomeManager biomes, BlockPos.MutableBlockPos pos, int x, int y, int z, int distance) {
        return biomes.getBiome(pos.set(x - distance, y, z)).is(ModBiomes.COMMENT_CANYON)
                && biomes.getBiome(pos.set(x + distance, y, z)).is(ModBiomes.COMMENT_CANYON)
                && biomes.getBiome(pos.set(x, y, z - distance)).is(ModBiomes.COMMENT_CANYON)
                && biomes.getBiome(pos.set(x, y, z + distance)).is(ModBiomes.COMMENT_CANYON);
    }

    private static void shapeColumn(
            ChunkAccess chunk, BlockPos.MutableBlockPos pos, int x, int z, int surface, int target,
            int floor, int distance, int along, int offset, int[] decks) {
        int entry = distance >= 13 && distance <= 15 && along >= -16 && along < -9
                ? 15 + (-9 - along) : -1;
        int upperRamp = distance >= 10 && distance <= 12 && along >= 13 && along <= 17
                ? 27 - along : -1;
        int middleRamp = distance >= 9 && distance <= 11 && along >= -18 && along <= -14
                ? 23 + along : -1;
        int exit = distance >= 6 && distance <= 8 && along >= 7 && along <= 11
                ? 11 - along : -1;
        if (entry >= 0 && target >= floor + entry) {
            target = floor + entry;
        }
        // 中层外沿在岩脊两侧逐步收进墙内，内侧留出绕行空间。
        int middleInset = Math.max(0, 4 - Math.abs(along + 2));
        boolean middleRecess = middleInset > 0 && distance >= 8 && distance < 8 + middleInset
                && target >= floor + 2 * LEVEL_HEIGHT;
        boolean middleRib = middleRecess && Math.abs(along + 2) <= 1 && distance >= 10;
        for (int level = 1; level <= 3; level++) {
            int deck = deckHeight(distance, along, level, x, z, offset);
            if (level == 3) {
                deck = Math.max(deck, Math.max(entry, upperRamp));
            } else if (level == 2) {
                deck = middleRecess ? -1 : Math.max(deck, middleRamp);
            } else {
                deck = middleRamp > LEVEL_HEIGHT ? -1 : Math.max(deck, exit);
            }
            decks[level - 1] = deck >= 0 && floor + deck <= target ? floor + deck : -1;
        }
        pos.set(x, target, z);
        // 逐格写入实心岩层，再在岩台上方留出三格净空。上层台面保留为真正的悬挑。
        // 抬升超过四格时，将新增部分接回原地表；岩台和凹口的净空仍由下方单独切出。
        int bottom = Math.min(target - 3, surface + 1);
        int middleDeck = floor + 2 * LEVEL_HEIGHT;
        if (middleRecess) {
            bottom = Math.min(bottom, middleDeck - 1);
        }
        for (int deck : decks) {
            if (deck >= 0) {
                bottom = Math.min(bottom, deck - 1);
            }
        }
        for (int y = Math.max(surface, target); y >= bottom; y--) {
            boolean open = y > target;
            for (int deck : decks) {
                open |= deck >= 0 && y > deck && y <= deck + 3;
            }
            if (middleRecess && y >= middleDeck - 1 && y <= middleDeck + 3 && y <= target) {
                // 切掉凹口处的台面和下沿；岩脊留在通行带的外侧。
                open = !middleRib;
            }
            BlockState layer = STRATA[Math.floorMod(Math.floorDiv(y, 3), STRATA.length)];
            chunk.setBlockState(pos.setY(y), open ? AIR : layer, false);
        }
    }

    private static int deckHeight(int distance, int along, int level, int x, int z, int offset) {
        int lip = 6 + (level - 1) * 2;
        int start = -17 + (level - 1) * 4;
        int end = 6 + (level - 1) * 3;
        // 上层坡道抵达中层时，向谷心多留一格绕行带，避开可能落在弯道的熔岩。
        if (level == 2 && distance >= 12 && distance <= 15 && along >= 10 && along <= 17
                && (distance > 12 || along <= 13)) {
            return 10;
        }
        if (level == 1 && distance >= 6 && distance <= 8 && along >= -18 && along <= -17) {
            return 5;
        }
        if (level == 1 && distance >= 9 && distance <= 11 && along == -18) {
            return 5;
        }
        if (level == 1 && distance <= 8 && along >= 11 && along <= 13 && distance >= 6) {
            return 0;
        }
        int height = level * LEVEL_HEIGHT;
        int walkingEdge = lip + 2;
        if (along < start || along > end || distance > 15) {
            return -1;
        }
        // 从内侧保留连续台面，外侧岩缘沿峡谷伸缩，在两端逐渐收进岩壁。
        if (distance >= walkingEdge) {
            return height;
        }
        int profile = offset + level * 41 + Math.floorDiv(x, 40) * 17;
        int setback = Mth.floor(rockEdge(z, 6, profile) * 4.0F) - 2;
        int tip = Math.min(along - start, end - along);
        int edge = Math.max(FLOOR_HALF_WIDTH + 1,
                Math.min(walkingEdge, lip + setback + Math.max(0, 3 - tip)));
        if (distance < edge) {
            return -1;
        }
        // 外挑的薄岩缘出现高低断口，内侧仍和坡道处于原来的高度。
        return distance == edge && rockEdge(z, 4, profile + 31) < 0.52F ? height - 1 : height;
    }

    private static float rockEdge(int z, int spacing, int profile) {
        int cell = Math.floorDiv(z, spacing);
        float fraction = Math.floorMod(z, spacing) / (float) spacing;
        return Mth.lerp(fraction, edgeSample(cell, profile), edgeSample(cell + 1, profile));
    }

    private static float edgeSample(int cell, int profile) {
        int hash = cell * 0x9E3779B9 + profile * 0x85EBCA6B;
        hash = (hash ^ (hash >>> 16)) * 0x7FEB352D;
        return ((hash ^ (hash >>> 15)) & 255) / 255.0F;
    }

    private static int centeredOffset(int coordinate, int spacing) {
        return Math.floorMod(coordinate + spacing / 2, spacing) - spacing / 2;
    }
}
