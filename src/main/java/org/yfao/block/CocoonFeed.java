package org.yfao.block;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.yfao.network.CocoonView;
import org.yfao.network.CocoonView.Headline;
import org.yfao.wol;
import org.yfao.worldgen.CocoonWorldgen;

/** 只有服务器保留读者本轮走过的路口。两种附件均不序列化，也不随死亡复制。 */
public final class CocoonFeed {
    private static final DeferredRegister<AttachmentType<?>> DATA =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, wol.MODID);
    private static final Supplier<AttachmentType<CocoonFeed>> SESSION = DATA.register("cocoon_session",
            () -> AttachmentType.builder(CocoonFeed::new).build());
    private static final Supplier<AttachmentType<Page>> VIEW = DATA.register("cocoon_view",
            () -> AttachmentType.builder(() -> new Page(CocoonView.CLEAR, "")).build());
    private static final String[] REPLIES = {"follow", "less", "anti", "others", "trending"};
    private final Set<BlockPos> visited = new HashSet<>();
    private BlockPos board;
    private Turn turn;
    private long arrived;
    private long refreshUntil;
    private int outsideTicks;
    private int refusals;
    private boolean following;
    private boolean quiet;

    private CocoonFeed() {}

    /** 仅接收服务端发来的个人视图；没有从客户端更改立场或开路的报文。 */
    public static void register(IEventBus bus) {
        DATA.register(bus);
        bus.addListener(CocoonFeed::packets);
        NeoForge.EVENT_BUS.addListener(CocoonFeed::tick);
        NeoForge.EVENT_BUS.addListener(CocoonFeed::changeDimension);
    }

    private static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(CocoonView.TYPE, CocoonView.CODEC,
                (view, context) -> {
                    Player reader = context.player();
                    reader.setData(VIEW, reader.getData(VIEW).next(view));
                });
    }

    /** 客户端按起始路口配对两站文案；正反立场、进度和计时都来自服务端。 */
    public record Page(CocoonView view, String topic) {
        private static final String[] TOPICS = {
                "", "directions.", "mayor.", "vote.", "doctor.", "creeper.", "comments."
        };

        private Page next(CocoonView incoming) {
            // 两站之间也会收到 CLEAR。只在面包广告出现时重新选题，折返和换一批都沿用原题。
            if (incoming.headline() != Headline.BREAD) {
                return new Page(incoming, topic);
            }
            BlockPos origin = incoming.board();
            int column = Math.floorDiv(origin.getX(), 64);
            int row = Math.floorDiv(origin.getZ(), 64);
            return new Page(incoming, TOPICS[Math.floorMod(column + 2 * row, TOPICS.length)]);
        }
    }

    /** 渲染时仅从本地玩家读取当前牌面。 */
    public static Page page(Player player) {
        return player.getData(VIEW);
    }

    private static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.hasData(SESSION)) {
            clear(player);
        }
    }

    private static void clear(ServerPlayer player) {
        player.removeData(SESSION);
        PacketDistributor.sendToPlayer(player, CocoonView.CLEAR);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }
        CocoonFeed session = player.hasData(SESSION) ? player.getData(SESSION) : null;
        if (!player.isAlive() || player.isSpectator()) {
            if (session != null) {
                clear(player);
            }
            return;
        }
        boolean checkNearby = player.tickCount % 5 == 0;
        if (session == null && !checkNearby) {
            return;
        }
        var biome = level.getBiome(player.blockPosition());
        boolean inside = biome.is(CocoonWorldgen.BIOME) || biome.is(CocoonWorldgen.EDGE);
        if (session != null) {
            session.outsideTicks = inside ? 0 : session.outsideTicks + 1;
            if (session.outsideTicks >= 200) {
                clear(player);
                return;
            }
        }
        if (!checkNearby || (session == null && !inside) || (session != null && session.quiet)) {
            return;
        }
        // 天然牌在区块中央，读牌半径六格。泉眼在东西相邻区块，沿用生成时的出口位置。
        int x = SectionPos.blockToSectionCoord(player.getBlockX());
        int z = SectionPos.blockToSectionCoord(player.getBlockZ());
        if (session != null && (atSpring(player, x - 1, z) || atSpring(player, x + 1, z))) {
            clear(player);
            player.getData(SESSION).quiet = true;
            tell(player, "different");
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
        if (chunk != null) {
            for (var entity : chunk.getBlockEntities().values()) {
                if (entity instanceof CocoonSignEntity sign && sign.natural()
                        && sign.getBlockPos().closerToCenterThan(player.position(), 6)) {
                    player.getData(SESSION).approach(player, sign.getBlockPos());
                    return;
                }
            }
        }
        if (session != null && session.board != null) {
            session.board = null;
            session.turn = null;
            session.sync(player);
        }
    }

    private static boolean atSpring(ServerPlayer player, int x, int z) {
        LevelChunk chunk = player.serverLevel().getChunkSource().getChunkNow(x, z);
        if (chunk != null) {
            for (var entity : chunk.getBlockEntities().values()) {
                if (entity instanceof CocoonSignEntity sign && sign.atOpenSpring(player.blockPosition())) {
                    return true;
                }
            }
        }
        return false;
    }

    private void approach(ServerPlayer player, BlockPos pos) {
        if (pos.equals(board)) {
            return;
        }
        if (visited.isEmpty()) {
            tell(player, "hint");
        }
        if (visited.size() < 3) {
            visited.add(pos);
        }
        board = pos;
        turn = new Turn(player.getId());
        arrived = player.serverLevel().getGameTime();
        refreshUntil = 0;
        sync(player);
    }

    /** 只在牌和机关均通过权限检查后调用。拒绝也算一次对面包的兴趣。 */
    static Turn interact(ServerPlayer player, BlockPos pos, boolean refuse) {
        CocoonFeed session = player.getData(SESSION);
        session.quiet = false;
        session.approach(player, pos);
        if (refuse || !session.following) {
            session.following = true;
            if (refuse) {
                session.refusals = Math.min(REPLIES.length - 1, session.refusals + 1);
                session.turn = new Turn(player.getId());
            }
            tell(player, REPLIES[session.refusals]);
            session.sync(player);
        }
        return session.turn;
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("cocoon." + wol.MODID + "." + key), true);
    }

    private void sync(ServerPlayer player) {
        Headline headline = Headline.BREAD;
        if (following && visited.size() == 2) {
            headline = refusals == 0 ? Headline.BENEFITS : Headline.RISKS;
        } else if (following && visited.size() == 3) {
            headline = refusals == 0 ? Headline.LOVE : Headline.HATE;
        }
        PacketDistributor.sendToPlayer(player, board == null ? CocoonView.CLEAR
                : new CocoonView(board, headline, arrived, refreshUntil));
    }

    /** 同一读者在本次靠近期间的凭据。只比对象身份，重连、换牌或拒绝后旧队列不能触发新一轮。 */
    static final class Turn {
        private final int playerId;

        Turn(int playerId) {
            this.playerId = playerId;
        }

        void refresh(ServerLevel level) {
            if (level.getEntity(playerId) instanceof ServerPlayer player && player.hasData(SESSION)) {
                CocoonFeed session = player.getData(SESSION);
                if (session.turn == this) {
                    session.refreshUntil = level.getGameTime() + 30;
                    session.sync(player);
                }
            }
        }
    }
}
