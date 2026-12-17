package org.yfao.message;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.yfao.registry.CocoonSigns;

/** 自然谏言只在生成时判断环境。场景和文案编号保存在文本键中，所有读者看到同一条。 */
enum MessageScene {
    LAVA("lava"), LEDGE("ledge"), SIGN("sign"), SHORE("shore"), DARK("dark"), OPEN("open");

    private static final int RADIUS = 4;
    private final String prefix;

    MessageScene(String key) {
        prefix = "scene." + key + ".";
    }

    Phrases.Text choose(RandomSource random) {
        // 每组前两句是线索或感想，后两句故意误导；已写入存档的键保持原意。
        int start = random.nextInt(3) == 0 ? 2 : 0;
        return new Phrases.Text(prefix + (start + random.nextInt(2)), "", "");
    }

    static MessageScene at(ServerLevel level, Ground site) {
        BlockPos origin = site.pos();
        Vec3 eye = site.center().add(0, 1.2, 0);
        MessageScene closest = null;
        int best = RADIUS * RADIUS;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                int distance = dx * dx + dz * dz;
                if (distance == 0 || distance > best) {
                    continue;
                }
                BlockPos column = origin.offset(dx, 0, dz);
                // 短射线最多跨两条区块边界。四角都已加载才取景，避免读入相邻区块。
                if (!level.hasChunkAt(column) || !level.hasChunkAt(origin.offset(dx, 0, 0))
                        || !level.hasChunkAt(origin.offset(0, 0, dz))) {
                    continue;
                }
                var scene = surface(level, column, site.center().y, eye);
                // 同距离优先熔岩、落差、路牌、水岸，避免遍历方向决定结果。
                if (scene != null && (closest == null || distance < best || scene.compareTo(closest) < 0)) {
                    best = distance;
                    closest = scene;
                }
            }
        }
        if (closest != null) {
            return closest;
        }
        return level.getMaxLocalRawBrightness(BlockPos.containing(site.center())) <= 4 ? DARK : OPEN;
    }

    private static MessageScene surface(ServerLevel level, BlockPos column, double floor, Vec3 eye) {
        // 从脚边往下找到第一层实物；埋在石头下的水和岩浆不算岸边。
        for (int dy = 1; dy >= -3; dy--) {
            BlockPos pos = column.above(dy);
            var state = level.getBlockState(pos);
            if (state.is(CocoonSigns.SIGN.get())) {
                return visible(level, eye, Vec3.atCenterOf(pos), pos) ? SIGN : null;
            }
            if (!state.getCollisionShape(level, pos).isEmpty()) {
                return null;
            }
            var fluid = state.getFluidState();
            if (!fluid.isEmpty()) {
                Vec3 top = Vec3.atBottomCenterOf(pos).add(0, fluid.getOwnHeight(), 0);
                if (!visible(level, eye, top, pos)) {
                    return null;
                }
                if (fluid.is(FluidTags.LAVA)) {
                    return LAVA;
                }
                return fluid.is(FluidTags.WATER) ? SHORE : null;
            }
        }
        // 四格以上的空落差才算断崖；只看崖口，避免视线被脚下的地面遮住。
        Vec3 lip = new Vec3(column.getX() + 0.5, floor + 0.15, column.getZ() + 0.5);
        return visible(level, eye, lip, column) ? LEDGE : null;
    }

    private static boolean visible(ServerLevel level, Vec3 eye, Vec3 target, BlockPos object) {
        var hit = level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(object);
    }
}
