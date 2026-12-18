package org.yfao.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.yfao.registry.CocoonSigns;

/** 固定绘制锚点，无服务端计时器。 */
public final class StrawFriendEntity extends BlockEntity {
    public StrawFriendEntity(BlockPos pos, BlockState state) {
        super(CocoonSigns.FRIEND_ANCHOR.get(), pos, state);
    }
}
