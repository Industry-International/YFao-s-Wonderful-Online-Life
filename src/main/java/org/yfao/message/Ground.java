package org.yfao.message;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 只选能完整容纳刻痕的水平面，薄雪按外观高度处理，楼梯可选任一踏面。 */
public record Ground(BlockPos pos, Vec3 center, double width, double depth) {
    public static final double READ_DISTANCE = 2.5;

    public static Optional<Ground> at(Level level, BlockPos pos, Vec3 aim) {
        if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)) {
            return Optional.empty();
        }
        var state = level.getBlockState(pos);
        var shape = state.is(Blocks.SNOW) ? state.getShape(level, pos) : state.getCollisionShape(level, pos);
        if (shape.isEmpty() || !state.getFluidState().isEmpty()) {
            return Optional.empty();
        }
        Ground best = null;
        // 使用半格采样作为候选中心，随后用实际形状验证承托面及上方空间。
        for (double x : new double[]{0.5, 0.25, 0.75}) {
            for (double z : new double[]{0.5, 0.25, 0.75}) {
                double y = shape.max(Direction.Axis.Y, x, z);
                if (y <= 0 || y > 1) {
                    continue;
                }
                double width = x == 0.5 ? 0.86 : 0.44;
                double depth = z == 0.5 ? 0.52 : 0.39;
                Vec3 center = Vec3.atLowerCornerOf(pos).add(x, y + 0.004, z);
                Ground candidate = new Ground(pos.immutable(), center, width, depth);
                if (best != null && !candidate.preferredTo(best, aim)) {
                    continue;
                }
                AABB footprint = new AABB(x - width / 2, y - 0.002, z - depth / 2,
                        x + width / 2, y, z + depth / 2);
                if (Shapes.joinIsNotEmpty(Shapes.create(footprint), shape, BooleanOp.ONLY_FIRST)) {
                    continue;
                }
                AABB space = new AABB(footprint.minX, y + 0.001, footprint.minZ,
                        footprint.maxX, y + 0.24, footprint.maxZ);
                if (intersects(shape, space)) {
                    continue;
                }
                if (space.maxY > 1) {
                    var above = level.getBlockState(pos.above());
                    if (!above.getFluidState().isEmpty() || above.is(Blocks.SNOW)
                            || intersects(above.getCollisionShape(level, pos.above()), space.move(0, -1, 0))) {
                        continue;
                    }
                }
                best = candidate;
            }
        }
        return Optional.ofNullable(best);
    }

    // 先选所点踏面的高度，再取最大承托面，避免边角落笔后按中心复核时换位。
    private boolean preferredTo(Ground other, Vec3 aim) {
        double height = Math.abs(center.y - aim.y);
        double otherHeight = Math.abs(other.center.y - aim.y);
        if (height != otherHeight) {
            return height < otherHeight;
        }
        double area = width * depth;
        double otherArea = other.width * other.depth;
        return area != otherArea ? area > otherArea
                : center.distanceToSqr(aim) < other.center.distanceToSqr(aim);
    }

    private static boolean intersects(VoxelShape shape, AABB bounds) {
        return Shapes.joinIsNotEmpty(shape, Shapes.create(bounds), BooleanOp.AND);
    }

    public boolean reachable(Player player, double distance) {
        if (player.position().distanceToSqr(center) > distance * distance) {
            return false;
        }
        return player.level().clip(new ClipContext(player.getEyePosition(), center,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }
}
