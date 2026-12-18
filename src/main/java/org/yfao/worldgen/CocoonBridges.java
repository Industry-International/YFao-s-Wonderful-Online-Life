package org.yfao.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.yfao.wol;

/** 河床跨越多个装饰区块，等两岸实际路面就绪再一次落桥。只在主世界服务器线程处理。 */
@EventBusSubscriber(modid = wol.MODID)
public final class CocoonBridges {
    private static final int MAX_SPAN = 48;
    private static final int APPROACH = 16;
    private static final LinkedHashSet<ChunkPos> PENDING = new LinkedHashSet<>();
    // 每个区块仅记落在本区块内的桥面行。跨区块、重登和只加载半座桥时也能辨别两岸。
    private static final DeferredRegister<AttachmentType<?>> DATA =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, wol.MODID);
    private static final Supplier<AttachmentType<List<Row>>> ROWS = DATA.register("cocoon_bridge_rows",
            () -> AttachmentType.<List<Row>>builder(() -> List.of()).serialize(Row.CODEC.listOf()).build());

    static void register(IEventBus bus) {
        DATA.register(bus);
    }

    /** 起点是该行西侧可行走的木板；两端坐标指向实际小径，便于判定玩家折返或过河。 */
    public record Row(BlockPos west, int width, BlockPos north, BlockPos south) {
        private static final Codec<Row> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("west").forGetter(Row::west),
                Codec.intRange(1, 6).fieldOf("width").forGetter(Row::width),
                BlockPos.CODEC.fieldOf("north").forGetter(Row::north),
                BlockPos.CODEC.fieldOf("south").forGetter(Row::south)
        ).apply(instance, Row::new));

        public int length() {
            return south.getZ() - north.getZ();
        }

        private void save(ServerLevel level) {
            int z = west.getZ() >> 4;
            for (int x = west.getX() >> 4; x <= (west.getX() + width - 1) >> 4; x++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                List<Row> rows = new ArrayList<>(chunk.getData(ROWS));
                rows.add(this);
                chunk.setData(ROWS, List.copyOf(rows));
                chunk.setUnsaved(true);
            }
        }
    }

    /** 只读玩家所在的已加载区块；跳跃仍在桥上，乘船、桥下和拆掉的桥面均不命中。 */
    public static Row at(ServerLevel level, BlockPos feet) {
        var chunk = level.getChunkSource().getChunkNow(feet.getX() >> 4, feet.getZ() >> 4);
        if (chunk == null || !chunk.hasData(ROWS)) return null;
        for (Row row : chunk.getData(ROWS)) {
            int dx = feet.getX() - row.west.getX();
            int dy = feet.getY() - row.west.getY();
            if (feet.getZ() != row.west.getZ() || dx < 0 || dx >= row.width || dy < 0 || dy > 2) continue;
            BlockState deck = chunk.getBlockState(row.west.offset(dx, 0, 0));
            if (deck.is(Blocks.OAK_PLANKS) || deck.is(Blocks.SPRUCE_PLANKS) || deck.is(Blocks.OAK_SLAB)) return row;
        }
        return null;
    }

    /** 游泳者仅在桥边约六格范围内开始记录绕行；不激活普通河流的推荐。 */
    public static Row nearDeck(ServerLevel level, BlockPos feet) {
        for (int dx = -6; dx <= 6; dx += 3) {
            Row row = at(level, new BlockPos(feet.getX() + dx, level.getSeaLevel() + 4, feet.getZ()));
            if (row != null && Math.abs(feet.getY() - level.getSeaLevel()) <= 2) return row;
        }
        return null;
    }

    private final ServerLevel level;
    private final FieldLayout layout;
    private final int sea;
    private final ChunkPos added;

    private CocoonBridges(ServerLevel level, ChunkPos added) {
        this.level = level;
        this.added = added;
        layout = new FieldLayout(level.getSeed());
        sea = level.getSeaLevel();
    }

    @SubscribeEvent
    public static void load(ChunkEvent.Load event) {
        // Load 回调时区块可能还没提升到 FULL，绝不在这里查询邻块。
        if (event.isNewChunk() && event.getLevel() instanceof ServerLevel level
                && level.dimension() == Level.OVERWORLD) {
            PENDING.add(event.getChunk().getPos());
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) PENDING.clear();
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        for (int i = 0; i < 6 && !PENDING.isEmpty(); i++) {
            ChunkPos chunk = PENDING.removeFirst();
            if (CocoonLandscape.density(level.getChunkSource().randomState().sampler(),
                    chunk.getMiddleBlockX(), chunk.getMiddleBlockZ()) == 1
                    && new CocoonBridges(level, chunk).connect()) break;
        }
    }

    // 不申请区块票，也不在生成线程读写世界。最后加载的桥头、桥身或护栏所在区块均能发起规划。
    private boolean connect() {
        if (!loaded(added.getMinBlockX(), added.getMinBlockZ())) return false;
        int near = added.getMiddleBlockX();
        int lane = layout.lane(near);
        if (Math.abs(lane - near) > 25) return false;
        int start = added.getMinBlockZ() - APPROACH;
        int end = added.getMaxBlockZ() + APPROACH;
        for (int z = start; z <= end; z++) {
            if (!water(x(lane, z), z)) continue;
            int first = z;
            int last = z;
            while (z - first < MAX_SPAN && water(x(lane, first - 1), first - 1)) first--;
            while (last - z < MAX_SPAN && water(x(lane, last + 1), last + 1)) last++;
            if (cross(lane, first, last)) {
                // 同一新生成区块可能还有第二条水道；留到下一刻再检查，限制单刻写入量。
                PENDING.add(added);
                return true;
            }
            z = last;
        }
        return false;
    }

    private int x(int lane, int z) {
        var row = layout.at(z);
        return lane + row.side() * row.bend();
    }

    private boolean loaded(int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
    }

    private boolean water(int x, int z) {
        return loaded(x, z) && level.getBlockState(new BlockPos(x, sea - 1, z)).is(Blocks.WATER)
                && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) == sea;
    }

    private boolean clearWater(int x, int z) {
        if (!water(x, z)) return false;
        for (int y = sea; y < deck() - 1; y++) {
            if (!level.getBlockState(new BlockPos(x, y, z)).isAir()) return false;
        }
        return true;
    }

    private BlockPos bank(int lane, int edge, int direction, int offset) {
        for (int i = 2; i <= APPROACH; i++) {
            int z = edge + direction * i;
            int x = x(lane, z);
            if (!loaded(x, z)) return null;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (2 * Math.abs(y - deck()) >= i || Math.abs(x - x(lane, edge) - offset) >= i) continue;
            BlockPos p = new BlockPos(x, y, z);
            var ground = level.getBlockState(p.below());
            if ((ground.is(Blocks.DIRT_PATH) || ground.is(Blocks.COARSE_DIRT))
                    && level.getBiome(p).is(CocoonWorldgen.BIOME)) return p;
        }
        return null;
    }

    private int deck() {
        return sea + 4;
    }

    private boolean cross(int lane, int first, int last) {
        if (last - first < 2 || !loaded(x(lane, first - 1), first - 1)
                || !loaded(x(lane, last + 1), last + 1)) return false;
        boolean river = false;
        for (int z = first; z <= last && !river; z++) {
            river = level.getBiome(new BlockPos(x(lane, z), sea - 1, z)).is(BiomeTags.IS_RIVER);
        }
        if (!river) return false;
        // 弯道贴着河岸走时，尝试附近更窄的截面。两侧仍接回原来的小径。
        for (int offset : new int[]{0, -3, 3, -6, 6}) {
            int mid = (first + last) / 2;
            if (!water(x(lane, mid) + offset, mid)) continue;
            int a = mid;
            int b = mid;
            while (mid - a < MAX_SPAN && water(x(lane, a - 1) + offset, a - 1)) a--;
            while (b - a < MAX_SPAN && water(x(lane, b + 1) + offset, b + 1)) b++;
            if (b - a + 1 > MAX_SPAN || b - a < 2
                    || !loaded(x(lane, a - 1) + offset, a - 1) || !loaded(x(lane, b + 1) + offset, b + 1)) continue;
            BlockPos north = bank(lane, a, -1, offset);
            BlockPos south = bank(lane, b, 1, offset);
            if (north == null || south == null) continue;
            int left = x(lane, a) + offset;
            int right = x(lane, b) + offset;
            if (Math.abs(right - left) > b - a) continue;
            if (build(north, south, a, b, left, right)) return true;
        }
        return false;
    }

    private static int interpolate(int start, int end, int distance, int length) {
        return start + Math.round((end - start) * (float) distance / length);
    }

    private record Change(BlockPos pos, BlockState state) {}

    private boolean build(BlockPos north, BlockPos south, int first, int last, int left, int right) {
        List<Change> plan = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        int previous = north.getX();
        boolean touched = false;
        int channel = 0;
        int clear = 0;
        for (int z = north.getZ() + 1; z < south.getZ(); z++) {
            int center;
            int height = deck() * 2;
            boolean span = z >= first && z <= last;
            if (span) {
                center = interpolate(left, right, z - first, last - first);
            } else {
                BlockPos anchor = z < first ? north : south;
                int length = Math.abs((z < first ? first : last) - anchor.getZ()) - 1;
                int distance = Math.abs(z - anchor.getZ()) - 1;
                center = interpolate(anchor.getX(), z < first ? left : right, distance, length);
                height = interpolate(anchor.getY() * 2, height, distance, length);
            }
            int y = (height - 1) >> 1;
            // 弯折处在外侧补一格木板和横向栅栏。相邻两排护栏共用一个横坐标，内侧保留三格净宽。
            int next = span && z < last ? interpolate(left, right, z + 1 - first, last - first) : center;
            int lo = Math.min(previous, Math.min(center, next)) - (span ? 2 : 1);
            int hi = Math.max(previous, Math.max(center, next)) + (span ? 2 : 1);
            int west = span ? center - 1 : lo;
            int east = span ? center + 1 : hi;
            rows.add(new Row(new BlockPos(west, y, z), east - west + 1, north, south));
            boolean pier = span && (z == first || z == last || last - z >= 4 && (z - first) % 6 == 0);
            boolean open = span && !pier;
            for (int x = lo; x <= hi; x++) {
                if (!loaded(x, z)) return false;
                BlockPos p = new BlockPos(x, y, z);
                if (added.x == (x >> 4) && added.z == (z >> 4)) touched = true;
                boolean rail = x < west || x > east;
                boolean post = pier && Math.abs(x - center) == 2;
                if (!column(plan, p, (height & 1) != 0, rail, post, span, x == center)) return false;
                if (open && !clearWater(x, z)) open = false;
            }
            clear = open ? clear + 1 : 0;
            channel = Math.max(channel, clear);
            previous = center;
        }

        if (!touched || channel < 3) return false;
        // 每列都通过检查后才写入；护栏连接在下方统一补齐，避免级联更新加载邻区块。
        for (Change change : plan) put(change.pos, change.state);
        for (Row row : rows) row.save(level);
        for (Change change : plan) {
            if (!change.state.is(Blocks.OAK_FENCE)) continue;
            BlockState fence = change.state;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos next = change.pos.relative(dir);
                if (!loaded(next.getX(), next.getZ())) continue;
                var neighbor = level.getBlockState(next);
                if (neighbor.is(Blocks.OAK_FENCE) || neighbor.is(Blocks.STRIPPED_SPRUCE_LOG)) {
                    fence = fence.setValue(switch (dir) {
                        case NORTH -> FenceBlock.NORTH;
                        case SOUTH -> FenceBlock.SOUTH;
                        case EAST -> FenceBlock.EAST;
                        default -> FenceBlock.WEST;
                    }, true);
                }
            }
            put(change.pos, fence);
        }
        return true;
    }

    private void put(BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static boolean soil(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.DIRT_PATH) || state.is(Blocks.CLAY) || state.is(Blocks.STONE);
    }

    private boolean column(List<Change> plan, BlockPos p, boolean slab, boolean rail, boolean post,
                           boolean span, boolean middle) {
        var biome = level.getBiome(p);
        if (!biome.is(CocoonWorldgen.BIOME) && !biome.is(BiomeTags.IS_RIVER)) return false;
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - 1;
        if (level.getBlockState(new BlockPos(p.getX(), surface, p.getZ())).is(Blocks.WATER)
                && p.getY() < sea + 2) return false;
        if (surface > p.getY() + 2 || surface < sea - 1) return false;
        var row = layout.at(p.getZ());
        int dx = row.across(p.getX()) - FieldLayout.SPRING_OFFSET;
        if (dx * dx + row.along() * row.along() <= FieldLayout.SHORE_SQUARED) return false;
        // 不切建筑、树干、机关、林泉或其他模组方块。
        for (int h = 0; h <= 3; h++) {
            BlockPos check = p.above(h);
            BlockState state = level.getBlockState(check);
            if (state.isAir()) continue;
            if (!soil(state) && !state.is(Blocks.SHORT_GRASS) && !state.is(Blocks.TALL_GRASS)
                    && !state.is(CocoonWorldgen.TALL_WHEAT.get())) return false;
            if (h > 0) plan.add(new Change(check, Blocks.AIR.defaultBlockState()));
        }
        BlockState planks = (middle || Math.floorMod(p.getX() + 3 * p.getZ(), 11) != 0
                ? Blocks.OAK_PLANKS : Blocks.SPRUCE_PLANKS).defaultBlockState();
        if (slab) planks = Blocks.OAK_SLAB.defaultBlockState();
        BlockState log = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        plan.add(new Change(p, post ? log : planks));
        if (rail) plan.add(new Change(p.above(), post ? log : Blocks.OAK_FENCE.defaultBlockState()));
        if (!post && !span && level.getBlockState(new BlockPos(p.getX(), sea - 1, p.getZ())).is(Blocks.WATER)) {
            return p.getY() >= sea + 2;
        }
        if (post || !span) {
            for (int h = 1; h <= 24; h++) {
                BlockPos below = p.below(h);
                var state = level.getBlockState(below);
                if (soil(state)) return true;
                if (state.is(Blocks.WATER) && !post) return false;
                if (!state.isAir() && !state.is(Blocks.WATER) && !state.is(CocoonWorldgen.TALL_WHEAT.get())
                        && !state.is(Blocks.SHORT_GRASS) && !state.is(Blocks.SEAGRASS)
                        && !state.is(Blocks.TALL_SEAGRASS) && !state.is(Blocks.TALL_GRASS)) return false;
                plan.add(new Change(below, post ? log : Blocks.COARSE_DIRT.defaultBlockState()));
            }
            return false;
        }
        return true;
    }
}
