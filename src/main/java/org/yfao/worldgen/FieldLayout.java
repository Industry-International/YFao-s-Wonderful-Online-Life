package org.yfao.worldgen;

/**
 * 以世界坐标排布麦田。路口与泉眼位于区块中央，所有区块都能独立算出同一条路的边界。
 * 纵向每隔 64 格出现一组相似地标，弯道遮住下一个路口，泉眼左右交替。
 */
final class FieldLayout {
    static final int SPACING = 64;
    static final int SPRING_OFFSET = 16;
    static final int SHORE_SQUARED = 6 * 6;
    static final int POOL_SQUARED = 6;
    private final int originX;
    private final int originZ;

    FieldLayout(long seed) {
        originX = 8 + 16 * ((int) (seed >>> 8) & 3);
        originZ = 8 + 16 * ((int) (seed >>> 16) & 3);
    }

    static int centered(int delta) {
        return Math.floorMod(delta + SPACING / 2, SPACING) - SPACING / 2;
    }

    int lane(int x) {
        return x - centered(x - originX);
    }

    Row at(int z) {
        int along = centered(z - originZ);
        int junction = Math.floorDiv(z - originZ + SPACING / 2, SPACING);
        int side = (junction & 1) == 0 ? 1 : -1;
        // 让引路的宽路在接近泉眼前弯开；两段的接缝位置与切线保持连续。
        double phase = along * Math.PI / SPACING;
        int bend = (int) Math.round(12 * Math.sin(phase) + 3 * Math.sin(2 * phase) * side);
        return new Row(originX, along, side, bend);
    }

    record Row(int origin, int along, int side, int bend) {
        int across(int x) {
            return centered(x - origin) * side;
        }

        // 路口在区块中央，牌与留白都在同一区块；避开弯道中心和泉边的田埂。
        int signAcross() {
            return side < 0 ? 2 : 1;
        }

        boolean signSite(int across) {
            return along == -side && across == signAcross();
        }

        boolean keepClear(int across) {
            boolean sweep = Math.abs(along + side) <= 1 && Math.abs(across - signAcross()) <= 1;
            // 保留通向蓝花束带的窄缝，麦束两侧继续遮挡远处的泉眼。
            boolean sight = along == side && across >= signAcross() && across <= 6;
            return sweep || sight;
        }

        // 麦垄随主路一起偏移；沿世界坐标连续排布，避免露出贯穿整片麦田的南北直线。
        boolean furrow(int x) {
            return Math.floorMod(x - origin - side * bend, 5) == 0;
        }

        boolean road(int across) {
            if (Math.abs(across - bend) <= 1) {
                return true;
            }
            // 一条窄田埂沿麦垄伸向泉眼，既能从大路折入，也能由田间横穿。
            return across >= -1 && across <= SPRING_OFFSET && along == 0;
        }
    }
}
