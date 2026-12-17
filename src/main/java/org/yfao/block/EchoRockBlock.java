package org.yfao.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class EchoRockBlock extends Block {
    public static final MapCodec<EchoRockBlock> CODEC = simpleCodec(EchoRockBlock::new);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty REPLY = IntegerProperty.create("reply", 0, 2);
    private static final VoxelShape SHAPE = box(2, 0, 2, 14, 7, 14);
    private static final int GLOW_TICKS = 32;

    public EchoRockBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(LIT, false).setValue(FACING, Direction.EAST).setValue(REPLY, 0));
    }

    @Override
    protected MapCodec<EchoRockBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT, FACING, REPLY);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (state.getValue(REPLY) != 0) {
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server) {
            Direction facing = state.getValue(FACING);
            BlockPos middle = pos.offset(-facing.getStepX(), -5, 6);
            BlockPos lower = pos.offset(-3 * facing.getStepX(), -10, -4);
            if (isReady(server, middle, facing, 1) && isReady(server, lower, facing, 2)) {
                server.scheduleTick(middle, this, 1);
                server.scheduleTick(lower, this, 17);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private boolean isReady(ServerLevel level, BlockPos pos, Direction facing, int reply) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        return state.is(this) && state.getValue(REPLY) == reply && state.getValue(FACING) == facing
                && !state.getValue(LIT) && !level.getBlockTicks().hasScheduledTick(pos, this);
    }

    /** 为落点附近的一块回声岩安排声光回应，成功安排时返回 true。 */
    public boolean ring(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getValue(LIT) || level.getBlockTicks().hasScheduledTick(pos, this)) {
            return false;
        }
        level.scheduleTick(pos, this, 1);
        return true;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int reply = state.getValue(REPLY);
        boolean lit = state.getValue(LIT);
        level.setBlock(pos, state.setValue(LIT, !lit), Block.UPDATE_ALL);
        if (!lit) {
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS,
                    1.5F, reply == 2 ? 0.75F : 1.0F);
            level.scheduleTick(pos, this, GLOW_TICKS);
        }
    }
}
