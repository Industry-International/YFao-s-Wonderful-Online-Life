package org.yfao.block;

import java.util.HashSet;
import java.util.Optional;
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
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.yfao.network.CocoonPulse;
import org.yfao.network.CocoonPulse.Interest;
import org.yfao.network.CocoonPulse.Stage;
import org.yfao.network.CocoonView;
import org.yfao.network.CrossingNotice;
import org.yfao.worldgen.CocoonBridges;
import org.yfao.network.CocoonView.Headline;
import org.yfao.network.SpringSound;
import org.yfao.network.WheatAd;
import org.yfao.wol;
import org.yfao.worldgen.CocoonWorldgen;

/** 只有服务器保留读者本轮走过的路口。附件均不序列化，也不随死亡复制。 */
public final class CocoonFeed {
    private static final DeferredRegister<AttachmentType<?>> DATA =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, wol.MODID);
    private static final Supplier<AttachmentType<CocoonFeed>> SESSION = DATA.register("cocoon_session",
            () -> AttachmentType.builder(CocoonFeed::new).build());
    private static final Supplier<AttachmentType<Page>> VIEW = DATA.register("cocoon_view",
            () -> AttachmentType.builder(() -> new Page(CocoonView.CLEAR, "")).build());
    private static final String[] REPLIES = {"follow", "less", "anti", "others", "trending"};
    private static final Supplier<AttachmentType<WheatAd>> PAPER = DATA.register("wheat_ad",
            () -> AttachmentType.builder(() -> WheatAd.HIDDEN).build());
    private static final Supplier<AttachmentType<CocoonPulse>> PULSE = DATA.register("cocoon_pulse",
            () -> AttachmentType.builder(() -> CocoonPulse.RESET).build());
    private static final Supplier<AttachmentType<SpringSound>> WATER = DATA.register("spring_sound",
            () -> AttachmentType.builder(() -> SpringSound.NONE).build());
    private static final Supplier<AttachmentType<Optional<CrossingNotice>>> NOTICE = DATA.register(
            "crossing_notice", () -> AttachmentType.builder(() -> Optional.<CrossingNotice>empty()).build());
    private final CocoonCrossing crossing = new CocoonCrossing();
    private static final int SAMPLE_TICKS = 5;
    private final int[] signIndex = new int[Interest.values().length];
    private int sign = -1;
    private int turns;
    private CocoonPulse sent = CocoonPulse.RESET;
    private final WheatAdFeed ads = new WheatAdFeed();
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
        NeoForge.EVENT_BUS.addListener(CocoonFeed::jump);
        NeoForge.EVENT_BUS.addListener(CocoonFeed::knockBack);
    }

    private static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(CrossingNotice.TYPE, CrossingNotice.CODEC,
                (notice, context) -> context.player().setData(NOTICE, java.util.Optional.of(notice)));
        event.registrar("1").optional().playToClient(SpringSound.TYPE, SpringSound.CODEC,
                (sound, context) -> context.player().setData(WATER, sound));
        event.registrar("1").playToClient(CocoonPulse.TYPE, CocoonPulse.CODEC,
                (pulse, context) -> context.player().setData(PULSE, pulse));
        event.registrar("1").playToClient(WheatAd.TYPE, WheatAd.CODEC,
                (ad, context) -> context.player().setData(PAPER, ad));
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

    /** 当前读者唯一的麦穗纸片。仅供本地渲染。 */
    public static WheatAd paper(Player player) {
        return player.getData(PAPER);
    }

    /** 当前读者的推荐档位、话题和路牌短句序号。 */
    public static CocoonPulse pulse(Player player) {
        return player.getData(PULSE);
    }

    /** 位置只供本地混音，净区仍由服务端裁定。 */
    public static SpringSound water(Player player) {
        return player.getData(WATER);
    }

    /** 客户端只消费一次，同一帧收到的旧提示不排队。 */
    public static CrossingNotice takeNotice(Player player) {
        return player.hasData(NOTICE) ? player.removeData(NOTICE).orElse(null) : null;
    }

    private static void setWater(ServerPlayer player, SpringSound water) {
        if (water.equals(water(player))) return;
        player.setData(WATER, water);
        if (player.connection.hasChannel(SpringSound.TYPE)) {
            PacketDistributor.sendToPlayer(player, water);
        }
    }

    private void update(ServerPlayer player, Stage stage) {
        if (sent.stage() != stage || sent.interest() != ads.interest()
                || sent.sign() != sign || sent.seen() != ads.shown()) {
            sent = new CocoonPulse(stage, ads.interest(), sign, ads.shown());
            PacketDistributor.sendToPlayer(player, sent);
        }
    }

    private void updateFeed(ServerPlayer player) {
        update(player, Stage.of(ads.shown(), visited.size(), following));
    }

    private static void jump(LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.hasData(SESSION)
                && player.onGround() && player.hurtTime == 0 && !player.hurtMarked
                && !player.isPassenger() && !player.getAbilities().flying && !player.isSpectator()) {
            player.getData(SESSION).ads.jump(player);
        }
    }

    private static void knockBack(LivingKnockBackEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.hasData(SESSION)) {
            player.getData(SESSION).ads.knockedBack(player);
        }
    }

    private static void changeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && player.hasData(SESSION)) {
            clear(player);
        }
    }

    private static void clear(ServerPlayer player) {
        setWater(player, SpringSound.NONE);
        player.getData(SESSION).ads.pause(player);
        PacketDistributor.sendToPlayer(player, CocoonPulse.RESET);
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
        boolean checkNearby = player.tickCount % SAMPLE_TICKS == 0;
        if (session == null && !checkNearby) {
            return;
        }
        var biome = level.getBiome(player.blockPosition());
        boolean field = biome.is(CocoonWorldgen.BIOME) || biome.is(CocoonWorldgen.EDGE);
        var row = field && !checkNearby ? null : CocoonBridges.at(level, player.blockPosition());
        boolean inside = field || row != null;
        if (session != null) {
            if (!inside) {
                session.ads.pause(player);
                if (session.sent.stage().active()) {
                    session.update(player, Stage.OUTSIDE);
                }
            }
            session.outsideTicks = inside ? 0 : session.outsideTicks + 1;
            if (session.outsideTicks >= 200) {
                clear(player);
                return;
            }
        }
        if (!checkNearby || (session == null && !inside)) return;
        // 即使推荐已暂停，也要更新岸边远近和离开林泉时的淡出。
        SpringSound spring = CocoonWorldgen.nearbySpring(level, player.blockPosition());
        setWater(player, spring);
        if (session != null && session.quiet) return;
        // 直接抵达林泉也可停播；尚无会话的玩家只获得清静，不生成空报告。
        if (spring.quiet()) {
            if (session != null) {
                session.ads.pause(player);
                PacketDistributor.sendToPlayer(player, CocoonView.CLEAR);
                session.update(player, Stage.SPRING);
                int seen = session.ads.shown();
                if (seen > 0) {
                    player.displayClientMessage(Component.translatable("cocoon." + wol.MODID + ".ad.summary", seen), true);
                }
                player.removeData(SESSION);
            }
            player.getData(SESSION).quiet = true;
            return;
        }
        player.getData(SESSION).crossing.sample(player, row);
        int x = SectionPos.blockToSectionCoord(player.getBlockX());
        int z = SectionPos.blockToSectionCoord(player.getBlockZ());
        LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
        if (chunk != null) {
            for (var entity : chunk.getBlockEntities().values()) {
                if (entity instanceof CocoonSignEntity sign && sign.natural()
                        && sign.getBlockPos().closerToCenterThan(player.position(), 6)) {
                    CocoonFeed reader = player.getData(SESSION);
                    reader.approach(player, sign.getBlockPos());
                    if (inside) {
                        reader.updateFeed(player);
                    }
                    return;
                }
            }
        }
        if (session != null && session.board != null) {
            session.board = null;
            session.sign = -1;
            session.turn = null;
            session.sync(player);
        }
        if (inside) {
            CocoonFeed reader = player.getData(SESSION);
            reader.ads.sample(player, SAMPLE_TICKS);
            reader.updateFeed(player);
        }
    }

    private void approach(ServerPlayer player, BlockPos pos) {
        ads.pause(player);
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
        turns = 0;
        sign = ads.shown() == 0 && !following ? -1 : nextSign();
        turn = new Turn(player.getId());
        arrived = player.serverLevel().getGameTime();
        refreshUntil = 0;
        sync(player);
    }

    private int nextSign() {
        int topic = ads.interest().ordinal();
        return topic * 3 + signIndex[topic]++ % 3;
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
        session.turns = refuse ? 0 : session.turns + 1;
        Interest choice = session.refusals >= 2 ? Interest.BOYCOTT
                : session.refusals > 0 ? Interest.REJECT : Interest.FOLLOW;
        session.ads.board(session.turns >= 3 ? Interest.SPIN : choice);
        session.sign = session.nextSign();
        var biome = player.serverLevel().getBiome(player.blockPosition());
        if (biome.is(CocoonWorldgen.BIOME) || biome.is(CocoonWorldgen.EDGE)) {
            session.updateFeed(player);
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
