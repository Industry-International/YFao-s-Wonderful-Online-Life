package org.yfao.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.yfao.registry.CocoonSigns;

/** 每次落扣只推进一档。空闲时无需每刻调用，区块保存时保留待转次数。 */
public final class CocoonSignEntity extends BlockEntity {
    public static final int TURN_TICKS = 10;
    private int turns;
    private long started;

    /** 每隔 64 格重复一个路口，三段牌文按路口序号循环。 */
    public int labelIndex() {
        return Math.floorMod(Math.floorDiv(worldPosition.getZ(), 64) + 1, 3);
    }

    public CocoonSignEntity(BlockPos pos, BlockState state) {
        super(CocoonSigns.BOARD.get(), pos, state);
    }

    void requestTurn(ServerLevel server) {
        if (turns >= 4) {
            return;
        }
        if (++turns == 1) {
            begin(server);
        }
        setChanged();
    }

    private void begin(ServerLevel server) {
        started = server.getGameTime();
        BlockState state = getBlockState();
        server.scheduleTick(worldPosition, state.getBlock(), TURN_TICKS);
        server.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
    }

    void latch(ServerLevel server) {
        if (turns == 0) {
            return;
        }
        turns--;
        BlockState next = getBlockState().setValue(CocoonSignBlock.FACING,
                getBlockState().getValue(CocoonSignBlock.FACING).getClockWise());
        server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS);
        server.playSound(null, worldPosition, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.55F, 0.8F);
        if (turns > 0) {
            begin(server);
        }
        setChanged();
    }

    /** 返回本档已转的刻数；负数为待机。只供客户端插值。 */
    public float elapsed(long gameTime, float partialTick) {
        return turns == 0 ? -1 : Math.max(0, gameTime - started + partialTick);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Turns", turns);
        tag.putLong("Started", started);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        turns = Math.clamp(tag.getInt("Turns"), 0, 4);
        started = tag.getLong("Started");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
