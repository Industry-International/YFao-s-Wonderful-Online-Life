package org.yfao.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.yfao.block.EchoRockBlock;
import org.yfao.registry.EchoStoneRegistry;

public final class ThrownEchoStone extends ThrowableItemProjectile {
    private static final int SEARCH_RADIUS = 3;

    public ThrownEchoStone(EntityType<? extends ThrownEchoStone> type, Level level) {
        super(type, level);
    }

    public ThrownEchoStone(Level level, LivingEntity owner) {
        super(EchoStoneRegistry.PROJECTILE.get(), owner, level);
    }

    @Override
    protected Item getDefaultItem() {
        return EchoStoneRegistry.ITEM.get();
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level() instanceof ServerLevel server) {
            if (hit instanceof BlockHitResult blockHit) {
                ringNearest(server, blockHit.getBlockPos());
            }
            discard();
        }
    }

    private void ringNearest(ServerLevel level, BlockPos impact) {
        BlockPos nearest = null;
        double nearestDistance = SEARCH_RADIUS * SEARCH_RADIUS + 1;
        for (BlockPos pos : BlockPos.betweenClosed(
                impact.offset(-SEARCH_RADIUS, -SEARCH_RADIUS, -SEARCH_RADIUS),
                impact.offset(SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS))) {
            double distance = pos.distSqr(impact);
            if (distance < nearestDistance && level.isLoaded(pos)
                    && level.getBlockState(pos).getBlock() instanceof EchoRockBlock) {
                nearest = pos.immutable();
                nearestDistance = distance;
            }
        }
        if (nearest != null) {
            BlockState state = level.getBlockState(nearest);
            ((EchoRockBlock) state.getBlock()).ring(level, nearest, state);
        }
    }
}
