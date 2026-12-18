package org.yfao.block;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.yfao.registry.CocoonSigns;

/** 每次落扣只推进一档。空闲时无需每刻调用，区块保存时保留待转次数。 */
public final class CocoonSignEntity extends BlockEntity {
    public static final int TURN_TICKS = 10;
    private static final int AD_COUNT = 36;
    private static final int MAX_TURNS = 4;
    private int turns;
    private long started;
    private BlockPos sheaf;
    private boolean opened;
    private final CocoonFeed.Turn[] pending = new CocoonFeed.Turn[MAX_TURNS];
    private CocoonFeed.Turn lastTurn;
    private int streak;

    /** 按位置固定广告。每隔 64 格给文案错开一位，避免相邻路口和并排放置的牌子撞词。 */
    public int labelIndex() {
        int z = worldPosition.getZ();
        return Math.floorMod(2 * worldPosition.getX() + z + Math.floorDiv(z, 64), AD_COUNT);
    }

    public CocoonSignEntity(BlockPos pos, BlockState state) {
        super(CocoonSigns.BOARD.get(), pos, state);
    }

    /** 只在生成时关联同区块的麦束；旧存档与玩家手放的牌默认没有关联。 */
    public void bindSheaf(BlockPos pos) {
        if (new ChunkPos(worldPosition).equals(new ChunkPos(pos))
                && Math.abs(pos.getY() - worldPosition.getY()) <= 8 && pos.getX() != worldPosition.getX()) {
            sheaf = pos.immutable();
            opened = false;
            setChanged();
        }
    }

    boolean natural() {
        return sheaf != null;
    }

    boolean atOpenSpring(BlockPos feet) {
        if (!opened || sheaf == null || Math.abs(feet.getY() - sheaf.getY()) > 8) {
            return false;
        }
        // 麦束在横路第 7 格，林泉在第 16 格。以泉区而非水方块为准，兼容坡面。
        int dx = feet.getX() - (sheaf.getX() + (sheaf.getX() > worldPosition.getX() ? 9 : -9));
        int dz = feet.getZ() - sheaf.getZ();
        return dx * dx + dz * dz <= 16;
    }

    void requestTurn(ServerLevel server, Player player) {
        if (natural() && !opened && (!server.mayInteract(player, sheaf)
                || !server.mayInteract(player, sheaf.above()))) {
            return;
        }
        if (natural() && player.isShiftKeyDown() && player.getMainHandItem().isEmpty()
                && player.getOffhandItem().isEmpty()) {
            if (player instanceof ServerPlayer reader) {
                CocoonFeed.interact(reader, worldPosition, true);
            }
            return;
        }
        if (turns >= MAX_TURNS) {
            return;
        }
        if (natural() && player instanceof ServerPlayer reader) {
            pending[turns] = CocoonFeed.interact(reader, worldPosition, false);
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
        // 存档恢复的档位没有操作者，只转牌。新操作从队尾排入，按真正落扣的顺序计数。
        CocoonFeed.Turn actor = pending[0];
        turns--;
        System.arraycopy(pending, 1, pending, 0, turns);
        pending[turns] = null;
        BlockState next = getBlockState().setValue(CocoonSignBlock.FACING,
                getBlockState().getValue(CocoonSignBlock.FACING).getClockWise());
        server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS);
        server.playSound(null, worldPosition, SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.55F, 0.8F);
        if (natural() && !opened && next.getValue(CocoonSignBlock.FACING) ==
                (sheaf.getX() > worldPosition.getX() ? Direction.EAST : Direction.WEST)) {
            if (server.getBlockState(sheaf).getBlock() instanceof WheatSheafBlock wheat && wheat.part(server, sheaf)) {
                opened = true;
            } else {
                sheaf = null;
            }
        }
        streak = actor == lastTurn ? streak + 1 : 1;
        lastTurn = actor;
        if (actor != null && streak == 4) {
            actor.refresh(server);
            streak = 0;
        }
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
        if (sheaf != null) {
            tag.putLong(opened ? "OpenedSheaf" : "Sheaf", sheaf.asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        turns = Math.clamp(tag.getInt("Turns"), 0, MAX_TURNS);
        started = tag.getLong("Started");
        Arrays.fill(pending, null);
        lastTurn = null;
        streak = 0;
        sheaf = null;
        opened = false;
        if (tag.contains("Sheaf", CompoundTag.TAG_LONG)) {
            bindSheaf(BlockPos.of(tag.getLong("Sheaf")));
        } else if (tag.contains("OpenedSheaf", CompoundTag.TAG_LONG)) {
            bindSheaf(BlockPos.of(tag.getLong("OpenedSheaf")));
            opened = natural();
        }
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
