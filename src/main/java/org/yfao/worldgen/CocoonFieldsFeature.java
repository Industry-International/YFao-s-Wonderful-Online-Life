package org.yfao.worldgen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.Fluids;
import org.yfao.block.CocoonSignBlock;
import org.yfao.block.CocoonSignEntity;
import org.yfao.block.StrawFriendBlock;
import org.yfao.block.WheatSheafBlock;
import org.yfao.registry.CocoonSigns;

/** 每个生成区块执行一次；逐列核对地表群系，边缘不向相邻群系铺麦。 */
final class CocoonFieldsFeature extends Feature<NoneFeatureConfiguration> {
    CocoonFieldsFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        WorldGenLevel level = context.level();
        ChunkPos chunk = new ChunkPos(context.origin());
        FieldLayout layout = new FieldLayout(level.getSeed());
        RandomSource random = context.random();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos sign = null;
        BlockPos sheaf = null;
        List<BlockPos> banks = new ArrayList<>();
        boolean placed = false;
        for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            FieldLayout.Row row = layout.at(z);
            for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                pos.set(x, y, z);
                if (y >= level.getMaxBuildHeight() - 4 || y <= level.getMinBuildHeight()) {
                    continue;
                }
                var biome = level.getBiome(pos);
                if (biome.is(CocoonWorldgen.EDGE)) {
                    placed |= plantEdge(context, pos);
                    continue;
                }
                if (!biome.is(CocoonWorldgen.BIOME)) {
                    continue;
                }
                int across = row.across(x);
                int distance = square(across - FieldLayout.SPRING_OFFSET) + square(row.along());
                BlockState ground = level.getBlockState(pos.below());
                if (distance > FieldLayout.SHORE_SQUARED && row.road(across) && isRoadBase(ground)) {
                    int top = pave(level, pos, random);
                    if (row.along() == 0 && across == 7) {
                        sheaf = new BlockPos(x, top, z);
                    }
                    placed = true;
                    continue;
                }
                if (!ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.DIRT)) {
                    continue;
                }
                placed = true;
                int edge = row.bend() - across;
                if (distance <= FieldLayout.SHORE_SQUARED) {
                    decorateSpring(context, pos, distance, across, row.along());
                    if (distance > FieldLayout.POOL_SQUARED && distance <= 16 && row.along() != 0) {
                        banks.add(pos.immutable());
                    }
                } else if (row.along() == -3 && (edge == 2 || edge == 3)) {
                    setBlock(level, pos, Blocks.HAY_BLOCK.defaultBlockState());
                    if (edge == 3) {
                        setBlock(level, pos.above(), Blocks.HAY_BLOCK.defaultBlockState());
                    }
                } else if (across == 6 && Math.abs(row.along()) == 1) {
                    // 原路口花位留空，侧面也能看见束带。
                    continue;
                } else if (row.signSite(across)) {
                    sign = pos.immutable();
                } else if (row.keepClear(across)) {
                    continue;
                } else if (!row.furrow(x) && random.nextInt(12) != 0) {
                    DoublePlantBlock.placeAt(level, CocoonWorldgen.TALL_WHEAT.get().defaultBlockState(),
                            pos, Block.UPDATE_CLIENTS);
                } else if (random.nextBoolean()) {
                    setBlock(level, pos, Blocks.SHORT_GRASS.defaultBlockState());
                }
            }
        }
        if (!banks.isEmpty()) {
            plantShore(level, banks, random);
        }
        if (sign != null && sheaf != null) {
            placeJunction(level, sign, sheaf);
        }
        return placed;
    }

    // 外沿是疏草和零星橡树，越往内麦穗越密。过渡区没有机关和重复路标。
    private boolean plantEdge(FeaturePlaceContext<NoneFeatureConfiguration> context, BlockPos pos) {
        WorldGenLevel level = context.level();
        BlockState soil = level.getBlockState(pos.below());
        if ((!soil.is(Blocks.GRASS_BLOCK) && !soil.is(Blocks.DIRT)) || !level.isEmptyBlock(pos.above())) {
            return false;
        }
        RandomSource random = context.random();
        var sampler = level.getLevel().getChunkSource().randomState().sampler();
        double density = CocoonLandscape.density(sampler, pos.getX(), pos.getZ());
        if (density < 0.4 && random.nextInt(360) == 0) {
            return level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(TreeFeatures.OAK)
                    .value().place(level, context.chunkGenerator(), random, pos.immutable());
        }
        if (random.nextFloat() < 0.02 + density * density * 0.7) {
            DoublePlantBlock.placeAt(level, CocoonWorldgen.TALL_WHEAT.get().defaultBlockState(), pos, Block.UPDATE_CLIENTS);
        } else if (random.nextInt(4) == 0) {
            setBlock(level, pos, Blocks.SHORT_GRASS.defaultBlockState());
        } else {
            return false;
        }
        return true;
    }

    // 等铺路结束再看坡高。只在空地立柱，水平扫过的九格内不能有障碍。
    private void placeJunction(WorldGenLevel level, BlockPos base, BlockPos sheaf) {
        BlockState wheat = CocoonWorldgen.SHEAF.get().defaultBlockState().setValue(WheatSheafBlock.NATURAL, true);
        if (!level.isEmptyBlock(base) || !level.isEmptyBlock(sheaf) || !level.isEmptyBlock(sheaf.above())
                || !wheat.canSurvive(level, sheaf) || Math.abs(sheaf.getY() - base.getY()) > 5) {
            return;
        }
        BlockPos board = base.above();
        for (BlockPos pos : BlockPos.betweenClosed(board.offset(-1, 0, -1), board.offset(1, 0, 1))) {
            if (!level.isEmptyBlock(pos)) {
                return;
            }
        }
        BlockState post = CocoonSigns.SIGN.get().defaultBlockState();
        if (post.canSurvive(level, base)) {
            // 同一列连续三个路口各需一、二、三档。相邻列、不同种子错开起始顺序。
            Direction exit = sheaf.getX() > base.getX() ? Direction.EAST : Direction.WEST;
            int phase = Math.floorMod(Math.floorDiv(base.getZ(), FieldLayout.SPACING)
                    + Math.floorDiv(base.getX(), FieldLayout.SPACING) + level.getSeed(), 3);
            Direction initial = switch (phase) {
                case 0 -> exit.getCounterClockWise();
                case 1 -> exit.getOpposite();
                default -> exit.getClockWise();
            };
            level.setBlock(base, post, Block.UPDATE_CLIENTS);
            level.setBlock(board, post.setValue(CocoonSignBlock.HALF, DoubleBlockHalf.UPPER)
                    .setValue(CocoonSignBlock.FACING, initial), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(board) instanceof CocoonSignEntity sign) {
                sign.bindSheaf(sheaf);
                DoublePlantBlock.placeAt(level, wheat, sheaf, Block.UPDATE_CLIENTS);
                placeFriend(level, base, exit);
            }
        }
    }

    // 与麦束分居主路两侧，避开转轴扫掠区。只替换草和本群系的高麦，不削坡。
    private static void placeFriend(WorldGenLevel level, BlockPos sign, Direction exit) {
        Direction away = exit.getOpposite();
        for (int steps = 3; steps <= 5; steps++) {
            BlockPos column = sign.relative(away, steps);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
            if (Math.abs(y - sign.getY()) > 1 || y + 2 >= level.getMaxBuildHeight()) continue;
            BlockPos base = new BlockPos(column.getX(), y, column.getZ());
            BlockState foot = level.getBlockState(base.below());
            if (!foot.is(BlockTags.DIRT) || !level.getBiome(base).is(CocoonWorldgen.BIOME)) continue;
            BlockState friend = CocoonSigns.FRIEND.get().defaultBlockState()
                    .setValue(StrawFriendBlock.NATURAL, true).setValue(StrawFriendBlock.FACING, exit);
            if (!friend.canSurvive(level, base) || !clearForFriend(level, base)) continue;
            // 袖口和举牌会探进相邻麦秆。仅给这两只手留出一格纵深，保留地形和麦墙机关。
            for (int side : new int[]{-1, 1}) {
                BlockPos shoulder = base.offset(0, 1, side);
                clearSleeve(level, shoulder);
                clearSleeve(level, shoulder.relative(exit));
            }
            for (int part = 0; part < 3; part++) {
                level.setBlock(base.above(part), friend.setValue(StrawFriendBlock.PART, part), Block.UPDATE_CLIENTS);
                // 上两段只是占位，不保留世界生成器为 EntityBlock 预留的空数据。
                if (part > 0) level.getChunk(base).removeBlockEntity(base.above(part));
            }
            // 世界生成时先解析底座的延迟标记，首次加载区块即可找到绘制锚点。
            level.getBlockEntity(base);
            return;
        }
    }

    private static void clearSleeve(WorldGenLevel level, BlockPos shoulder) {
        BlockState wheat = level.getBlockState(shoulder);
        if (!wheat.is(CocoonWorldgen.TALL_WHEAT.get())) return;
        BlockPos foot = wheat.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER ? shoulder : shoulder.below();
        if (level.getBlockState(foot).is(wheat.getBlock()) && level.getBlockState(foot.above()).is(wheat.getBlock())) {
            level.setBlock(foot.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(foot, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static boolean clearForFriend(WorldGenLevel level, BlockPos base) {
        for (int side = -1; side <= 1; side++) {
            for (int h = side == 0 ? 0 : 1; h <= 2; h++) {
                BlockState state = level.getBlockState(base.offset(0, h, side));
                if (!state.isAir() && !state.is(Blocks.SHORT_GRASS)
                        && !state.is(CocoonWorldgen.TALL_WHEAT.get())) return false;
            }
        }
        return true;
    }

    private static boolean isRoadBase(BlockState ground) {
        return ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.DIRT)
                || ground.is(BlockTags.BASE_STONE_OVERWORLD) || ground.is(Blocks.GRAVEL);
    }

    // 只填浅坎，按与坡顶的水平步数逐格降低；保留深谷、水面和人工建筑。
    private int pave(WorldGenLevel level, BlockPos surface, RandomSource random) {
        int y = surface.getY();
        int top = y;
        BlockPos.MutableBlockPos sample = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int steps = Math.abs(dx) + Math.abs(dz);
                if (steps == 0 || steps > 3) {
                    continue;
                }
                int x = surface.getX() + dx;
                int z = surface.getZ() + dz;
                int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                int target = height - steps;
                if (target > top && target <= y + 3) {
                    BlockState base = level.getBlockState(sample.set(x, height - 1, z));
                    if (isRoadBase(base) || base.is(Blocks.DIRT_PATH) || base.is(Blocks.COARSE_DIRT)) {
                        top = target;
                    }
                }
            }
        }
        for (int i = 0; i < top - y; i++) {
            setBlock(level, surface.above(i - 1), Blocks.DIRT.defaultBlockState());
        }
        Block path = random.nextInt(6) == 0 ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH;
        setBlock(level, surface.above(top - y - 1), path.defaultBlockState());
        return top;
    }

    private static int square(int value) {
        return value * value;
    }

    private void decorateSpring(FeaturePlaceContext<NoneFeatureConfiguration> context,
                                BlockPos pos, int distance, int across, int along) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        if (distance <= FieldLayout.POOL_SQUARED) {
            BlockPos bed = pos.below();
            if (holdsWater(level, bed)) {
                setBlock(level, bed, Blocks.WATER.defaultBlockState());
                level.scheduleTick(bed, Fluids.WATER, 1);
            }
        } else if (Math.abs(along) == 4 && across == FieldLayout.SPRING_OFFSET + 1) {
            level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(TreeFeatures.OAK)
                    .value().place(level, context.chunkGenerator(), random, pos.immutable());
        }
    }

    // 泉区整个落在一个区块内，等池水与岸树都就位后再抽取花位，避免先扫到的半岸缺花。
    private void plantShore(WorldGenLevel level, List<BlockPos> banks, RandomSource random) {
        int remaining = 2 + random.nextInt(3);
        BlockState flower = CocoonWorldgen.FLOWER.get().defaultBlockState();
        while (remaining > 0 && !banks.isEmpty()) {
            BlockPos pos = banks.remove(random.nextInt(banks.size()));
            if (!level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above()) || !flower.canSurvive(level, pos)) {
                continue;
            }
            if (besidePool(level, pos)) {
                setBlock(level, pos, flower);
                remaining--;
            }
        }
    }

    private static boolean besidePool(WorldGenLevel level, BlockPos pos) {
        int x = (pos.getX() & 15) - 8;
        int z = (pos.getZ() & 15) - 8;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (square(x + dx) + square(z + dz) > FieldLayout.POOL_SQUARED) continue;
                BlockPos water = pos.offset(dx, -1, dz);
                if (level.getBlockState(water).is(Blocks.WATER) || level.getBlockState(water.below()).is(Blocks.WATER)) {
                    return true;
                }
            }
        }
        return false;
    }

    // 只在地面能兜住水的地方开浅池，不封洞、不覆盖其他结构。
    private static boolean holdsWater(WorldGenLevel level, BlockPos bed) {
        if (!level.getBlockState(bed.below()).isSolidRender(level, bed.below())) {
            return false;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = bed.relative(direction);
            BlockState state = level.getBlockState(neighbor);
            if (!state.is(Blocks.WATER) && !state.isSolidRender(level, neighbor)) {
                return false;
            }
        }
        return true;
    }
}
