package org.yfao.worldgen;

/** 一侧岩壁在世界坐标 Z 上的横截面。仅依赖种子和坐标，不读取相邻区块。 */
final class CanyonProfile {
    static final int SPACING = 160;
    static final int MAX_WIDTH = 80;
    static final int MAX_DEPTH = 120;
    private static final int REACH = 48;
    private static final int ECHO_OFFSET = 7;
    private static final int MAX_LEVELS = 18;
    private final int key;
    private final int bendKey;
    private final int origin;
    private final int phase;
    private final int seaLevel;
    private final int side;
    private final int[] edges = new int[MAX_LEVELS + 1];
    private final int[] heights = new int[MAX_LEVELS + 1];
    private final int[] recess = new int[MAX_LEVELS + 1];
    private int levels;
    private int width;
    private int bedRipple;
    private int fork;
    private int forkWidth;
    private int forkDepth;

    CanyonProfile(long seed, int valley, int seaLevel, int side) {
        this.key = (int) (seed ^ (seed >>> 32)) + valley * 347;
        this.bendKey = (int) seed;
        this.phase = (2 - Math.floorMod(seed, 3)) * 16;
        this.origin = valley * SPACING - Math.floorMod(seed, SPACING);
        this.seaLevel = seaLevel;
        this.side = side;
    }

    static int nearestValley(int x, long seed) {
        return Math.floorDiv(x + Math.floorMod(seed, SPACING) + SPACING / 2, SPACING);
    }

    static boolean hasEchoSite(int minZ, long seed) {
        return Math.floorMod(minZ, REACH) == (2 - Math.floorMod(seed, 3)) * 16;
    }

    int center(int z) {
        int along = Math.floorMod(z - phase - ECHO_OFFSET + REACH / 2, REACH) - REACH / 2;
        int anchor = z - along;
        int offset = Integer.signum(along) * Math.max(0, Math.abs(along) - 6);
        int t = anchor + Math.round(offset * 4 / 3F);
        return origin + Math.round(17 * noise(t, 96, bendKey) + 5 * noise(t, 32, bendKey + 3));
    }

    // 谷床在长波深槽上叠加较短的盆地和石脊。罕见深槽可以下穿 Y=0。
    private int bed(int z) {
        float trough = Math.max(0, -noise(z, 176, key + 17) - 0.55F);
        return seaLevel - 40 + Math.round(13 * noise(z, 84, key + 1)
                + 9 * noise(z, 31, key + 5) - 58 * trough);
    }

    /** 自下而上生成岩台边缘；每段只有局部回声岩台采用五格层差。 */
    void sample(int z) {
        int bank = key + 121 * side;
        int along = Math.floorMod(z - phase - ECHO_OFFSET + REACH / 2, REACH) - REACH / 2;
        int anchor = z - along;
        int turn = Math.abs(along);
        // 折返道内使用局部基准；两段之间各留八格衔接不同高度的谷床。
        int next = anchor + Integer.signum(along) * REACH;
        float mix = Math.max(0, turn - 16) / 16F;
        int y = bed(anchor);
        int nextY = mix == 0 ? y : bed(next);
        bedRipple = Math.round(5 * noise(z, 19, key + 99) + 2 * noise(z, 12, key + 12));
        width = Math.round(55 + 19 * noise(z, 89, bank) + 6 * noise(z, 28, bank + 14));
        int radius = floorWidth(anchor, bank);
        int nextRadius = mix == 0 ? radius : floorWidth(next, bank);
        heights[0] = interpolate(y, nextY, mix);
        int rim = seaLevel + 29 + Math.round(10 * noise(z, 55, bank + 6));
        levels = 0;
        // 侧沟在谷壁上分叉，向外逐渐变浅。
        fork = Math.abs(Math.floorMod(z + Math.floorMod(bank, 91), 91) - 45);
        forkWidth = Math.round(6 + 3 * noise(z, 56, bank + 7));
        forkDepth = Math.round(11 + 7 * noise(z, 64, bank + 41));
        for (int i = 1; i <= MAX_LEVELS; i++) {
            int edge = interpolate(radius, nextRadius, mix);
            if (edge >= width - 3 || interpolate(y, nextY, mix) >= rim) {
                break;
            }
            int salt = bank + i * 47;
            int rise = stepHeight(i, anchor, salt);
            int nextRise = mix == 0 ? rise : stepHeight(i, next, salt);
            // 在相反两端交替接通上下平台，保留一侧连续的回折步道。
            int bend = Math.max(rise + 6, 13 + Math.round(noise(anchor, 70, salt + 16)));
            int direction = i % 2 == 0 ? side : -side;
            int notch = Math.min(rise, Math.max(0, rise + 1 - Math.abs(along - direction * bend)));
            notch = Math.min(notch, REACH / 2 - turn);
            edges[i] = edge;
            y += rise;
            nextY += nextRise;
            heights[i] = Math.min(rim, interpolate(y, nextY, mix) - notch);
            recess[i] = Math.round(1 + noise(z, 8, salt + 8));
            radius += span(i, anchor, salt);
            if (mix > 0) {
                nextRadius += span(i, next, salt);
            } else {
                nextRadius = radius;
            }
            levels = i;
        }
    }

    private static int interpolate(int current, int next, float weight) {
        return Math.round(current + weight * (next - current));
    }

    private static int stepHeight(int index, int anchor, int salt) {
        return index == 3 || index == 4 ? 5 : 7 + Math.round(2.5F * noise(anchor, 61, salt));
    }

    private int span(int index, int anchor, int salt) {
        return index == 3 ? 2 : Math.max(2,
                Math.round(3.1F + 1.2F * noise(anchor, 32, salt + 9) + (width - 55) / 18F));
    }

    private int floorWidth(int anchor, int bank) {
        return Math.max(3, Math.round(5 + 3 * noise(anchor, 52, key + 4) + noise(anchor, 13, bank)));
    }

    int level(int distance) {
        int i = 0;
        while (i < levels && distance >= edges[i + 1]) {
            i++;
        }
        return i;
    }

    int surface(int distance, int level, int original) {
        int height = heights[level];
        if (level == 0) {
            // 谷底中央有浅盆地和石脊，向两岸逐格收敛至折返道的入口高度。
            int limit = Math.max(0, edges[1] - distance - 1);
            height += Math.max(-limit, Math.min(limit, bedRipple));
        }
        // 随距谷心的距离弯折侧沟；保留中央步道和谷底，融入外侧山体。
        int gully = Math.abs(fork - distance / 3);
        if (distance > width / 2 && gully < forkWidth) {
            height -= Math.min(distance - width / 2, forkDepth * (forkWidth - gully) / forkWidth);
        }
        int target = Math.min(original + Math.min(8, Math.max(0, original - seaLevel - 1)), height);
        target = Math.max(original - MAX_DEPTH, target);
        int fade = Math.min(1 + width / 4, width - distance);
        return original + (target - original) * fade / (1 + width / 4);
    }

    int width() {
        return width;
    }

    /** 只在自然台阶有足够厚度时切出悬挑，避开坡道和收浅带。 */
    int overhang(int distance, int level, int target) {
        if (level == 0 || distance - edges[level] >= recess[level] || target != heights[level]) {
            return Integer.MIN_VALUE;
        }
        int lower = heights[level - 1];
        return target >= lower + 5 ? lower : Integer.MIN_VALUE;
    }

    private static float noise(int coordinate, int spacing, int salt) {
        int cell = Math.floorDiv(coordinate, spacing);
        float f = Math.floorMod(coordinate, spacing) / (float) spacing;
        f = f * f * (3 - 2 * f);
        return (1 - f) * sampleValue(cell, salt) + f * sampleValue(cell + 1, salt);
    }

    private static float sampleValue(int cell, int salt) {
        int hash = cell * 0x9E3779B9 + salt * 0x85EBCA6B;
        hash = (hash ^ (hash >>> 16)) * 0x7FEB352D;
        return ((hash ^ (hash >>> 15)) & 65535) / 32767.5F - 1;
    }
}
