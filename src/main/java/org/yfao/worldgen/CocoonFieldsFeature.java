package org.yfao.worldgen;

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
        Direction initial = Direction.EAST;
        boolean placed = false;
        for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
            FieldLayout.Row row = layout.at(z);
            for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                pos.set(x, y, z);
                if (y >= level.getMaxBuildHeight() - 4 || y <= level.getMinBuildHeight()
                        || !level.getBiome(pos).is(CocoonWorldgen.BIOME)) {
                    continue;
                }
                int across = row.across(x);
                int distance = square(across - FieldLayout.SPRING_OFFSET) + square(row.along());
                BlockState ground = level.getBlockState(pos.below());
                if (distance > 36 && row.road(across) && isRoadBase(ground)) {
                    pave(level, pos, random);
                    placed = true;
                    continue;
                }
                if (!ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.DIRT)) {
                    continue;
                }
                placed = true;
                int edge = row.bend() - across;
                if (distance <= 36) {
                    decorateSpring(context, pos, distance, across, row.along());
                } else if (row.along() == -3 && (edge == 2 || edge == 3)) {
                    setBlock(level, pos, Blocks.HAY_BLOCK.defaultBlockState());
                    if (edge == 3) {
                        setBlock(level, pos.above(), Blocks.HAY_BLOCK.defaultBlockState());
                    }
                } else if (across == 6 && Math.abs(row.along()) == 1) {
                    setBlock(level, pos, Blocks.CORNFLOWER.defaultBlockState());
                } else if (row.signSite(across)) {
                    sign = pos.immutable();
                    initial = row.side() < 0 ? Direction.EAST : Direction.WEST;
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
        if (sign != null) {
            placeSign(level, sign, initial);
        }
        return placed;
    }

    // 等铺路结束再看坡高。只在空地立柱，水平扫过的九格内不能有障碍。
    private void placeSign(WorldGenLevel level, BlockPos base, Direction initial) {
        if (!level.isEmptyBlock(base)) {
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
            level.setBlock(base, post, Block.UPDATE_CLIENTS);
            level.setBlock(board, post.setValue(CocoonSignBlock.HALF, DoubleBlockHalf.UPPER)
                    .setValue(CocoonSignBlock.FACING, initial), Block.UPDATE_CLIENTS);
        }
    }

    private static boolean isRoadBase(BlockState ground) {
        return ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.DIRT)
                || ground.is(BlockTags.BASE_STONE_OVERWORLD) || ground.is(Blocks.GRAVEL);
    }

    // 只填浅坎，按与坡顶的水平步数逐格降低；保留深谷、水面和人工建筑。
    private void pave(WorldGenLevel level, BlockPos surface, RandomSource random) {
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
    }

    private static int square(int value) {
        return value * value;
    }

    private void decorateSpring(FeaturePlaceContext<NoneFeatureConfiguration> context,
                                BlockPos pos, int distance, int across, int along) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        if (distance <= 6) {
            BlockPos bed = pos.below();
            if (holdsWater(level, bed)) {
                setBlock(level, bed, Blocks.WATER.defaultBlockState());
                level.scheduleTick(bed, Fluids.WATER, 1);
            }
        } else if (Math.abs(along) == 4 && across == FieldLayout.SPRING_OFFSET + 1) {
            level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolderOrThrow(TreeFeatures.OAK)
                    .value().place(level, context.chunkGenerator(), random, pos.immutable());
        } else if (along != 0 && random.nextInt(6) == 0) {
            setBlock(level, pos, Blocks.CORNFLOWER.defaultBlockState());
        }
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
