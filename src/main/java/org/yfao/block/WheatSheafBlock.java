package org.yfao.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 天然麦束只在对应木牌落扣时分开。手放麦束始终是独立的装饰。 */
public final class WheatSheafBlock extends DoublePlantBlock {
    public static final MapCodec<WheatSheafBlock> CODEC = simpleCodec(WheatSheafBlock::new);
    public static final BooleanProperty NATURAL = BooleanProperty.create("natural");
    private static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    private static final VoxelShape SHEAF = box(2, 0, 0, 14, 16, 16);

    public WheatSheafBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(NATURAL, false).setValue(OPEN, false));
    }

    @Override
    public MapCodec<WheatSheafBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NATURAL, OPEN);
    }

    @Override
    protected boolean mayPlaceOn(BlockState ground, BlockGetter level, BlockPos pos) {
        return ground.is(Blocks.DIRT_PATH) || super.mayPlaceOn(ground, level, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(OPEN) ? Shapes.empty() : SHEAF;
    }

    private boolean matches(BlockState state, DoubleBlockHalf half, boolean open) {
        return state.is(this) && state.getValue(NATURAL) && state.getValue(HALF) == half && state.getValue(OPEN) == open;
    }

    boolean part(ServerLevel level, BlockPos pos) {
        BlockState bottom = level.getBlockState(pos);
        BlockState top = level.getBlockState(pos.above());
        if (!matches(bottom, DoubleBlockHalf.LOWER, false) || !matches(top, DoubleBlockHalf.UPPER, false)) {
            return false;
        }
        level.setBlock(pos, bottom.setValue(OPEN, true), UPDATE_CLIENTS);
        level.setBlock(pos.above(), top.setValue(OPEN, true), UPDATE_CLIENTS);
        level.playSound(null, pos, SoundEvents.GRASS_BREAK, SoundSource.BLOCKS, 0.65F, 0.85F);
        for (int side : new int[]{-1, 1}) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, top),
                    pos.getX() + 0.5, pos.getY() + 1.3, pos.getZ() + 0.5 + side * 0.4,
                    5, 0.18, 0.22, 0.08, 0.035);
        }
        level.scheduleTick(pos, this, 6);
        return true;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // 延迟收尾前再检查一次，保护这几刻间新放的方块。移除根部会同步清掉上半株。
        if (matches(state, DoubleBlockHalf.LOWER, true)
                && matches(level.getBlockState(pos.above()), DoubleBlockHalf.UPPER, true)) {
            level.removeBlock(pos, false);
        }
    }
}
