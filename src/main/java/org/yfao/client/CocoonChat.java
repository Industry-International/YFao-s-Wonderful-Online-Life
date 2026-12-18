package org.yfao.client;

import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.yfao.block.CocoonFeed;
import org.yfao.network.CocoonPulse;
import org.yfao.network.CrossingNotice;
import org.yfao.worldgen.CocoonWorldgen;
import org.yfao.network.CocoonPulse.Interest;
import org.yfao.network.CocoonPulse.Stage;
import org.yfao.wol;

/** 聊天栏是本机的第三个推荐位。只记住原版队列内的对象，不另存消息正文。 */
@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class CocoonChat {
    private static final String KEY = "cocoon." + wol.MODID + ".link.";
    private static final int COOLDOWN = 120;
    private static final int BATCH = 20;
    private static final RandomSource RANDOM = RandomSource.create();
    private static final Set<GuiMessage> FOLDED = Collections.newSetFromMap(new WeakHashMap<>());
    private static Component candidate;
    private static LocalPlayer owner;
    private static Session session = new Session();

    private CocoonChat() {}

    // 只标记 NeoForge 已允许显示的普通他人发言。私聊、队聊、系统提示和自己的消息不参与。
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void received(ClientChatReceivedEvent.Player event) {
        LocalPlayer reader = Minecraft.getInstance().player;
        candidate = null;
        var bound = event.getBoundChatType();
        if (reader == null || event.isSystem() || reader.getUUID().equals(event.getSender())
                || bound == null || !bound.chatType().is(ChatType.CHAT) || !enabled(reader)) {
            return;
        }
        Stage stage = CocoonFeed.pulse(reader).stage();
        if (stage.active() && RANDOM.nextInt(100) < stage.percent) {
            candidate = event.getMessage();
        }
    }

    /** 只在聊天框排版时调用；刷新窗口时仍折叠同一条，不重复计数。 */
    public static boolean folded(GuiMessage message) {
        if (candidate != null && candidate == message.content()) {
            candidate = null;
            FOLDED.add(message);
            session.filter();
            return true;
        }
        return !FOLDED.isEmpty() && FOLDED.contains(message);
    }

    private static boolean enabled(LocalPlayer reader) {
        return reader.isAlive() && !reader.isSpectator()
                && Minecraft.getInstance().options.chatVisibility().get() == ChatVisiblity.FULL;
    }

    private static void reveal() {
        candidate = null;
        if (!FOLDED.isEmpty()) {
            FOLDED.clear();
            Minecraft.getInstance().gui.getChat().rescaleChat();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reveal();
        owner = null;
        session = new Session();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (owner != mc.player) {
            reveal();
            owner = mc.player;
            session = new Session();
        }
        candidate = null;
        if (owner == null || mc.isPaused()) return;
        CocoonPulse pulse = CocoonFeed.pulse(owner);
        CrossingNotice notice = CocoonFeed.takeNotice(owner);
        if (!pulse.stage().active() || !enabled(owner)) {
            reveal();
            // 从桥上跳进原版河道后，推荐已暂停。只处理这一次落水，不恢复聊天折叠或后续推送。
            if (pulse.stage() == Stage.OUTSIDE && notice == CrossingNotice.SPLASH && enabled(owner)
                    && session.clock >= session.nextAllowed) {
                write("assistant", Component.translatable(KEY + "bridge.splash"));
                session.nextAllowed = session.clock + COOLDOWN;
                session.delivered++;
            }
            if (pulse.stage() == Stage.SPRING && session.stage != Stage.SPRING && enabled(owner)) {
                session.report(pulse.seen());
            }
            if (pulse.stage() == Stage.RESET && session.stage != Stage.RESET) {
                session = new Session();
            }
            session.pause(pulse.stage().active() ? Stage.OUTSIDE : pulse.stage());
            return;
        }
        if (session.stage == Stage.SPRING) session = new Session();
        session.route(notice);
        session.advance(pulse);
    }

    /** 只有看着身边的天然稻友时才邀赛，和其他推送共用冷却。 */
    static boolean invite(LocalPlayer player) {
        if (!enabled(player) || session.clock < session.nextAllowed) return false;
        write("channel.1", Component.translatable(KEY + "push.19"));
        session.delivered++;
        session.nextAllowed = session.clock + COOLDOWN;
        session.schedule();
        return true;
    }

    private static void write(String label, Component text) {
        Minecraft.getInstance().gui.getChat().addMessage(Component.translatable(KEY + label)
                .withStyle(ChatFormatting.GOLD).append(" ").append(text.copy().withStyle(ChatFormatting.GRAY)));
    }

    private static final class Session {
        private final int[] pushes = new int[Interest.values().length];
        private final int[] offers = new int[Interest.values().length];
        private int reasons = RANDOM.nextInt(24);
        private Stage stage = Stage.RESET;
        private int clock;
        private int nextPush;
        private int nextAllowed;
        private int batchEnd;
        private int pending;
        private int filtered;
        private int delivered;
        private int readingTicks;
        private boolean announced;

        private boolean atEdge;
        private boolean inField;
        private boolean left;
        private int visits;
        private int idle;
        private BlockPos last;
        private int migration;
        private String context;

        void route(CrossingNotice crossing) {
            var pos = owner.blockPosition();
            var area = owner.level().getBiome(pos);
            boolean edge = area.is(CocoonWorldgen.EDGE);
            boolean core = area.is(CocoonWorldgen.BIOME);
            context = null;
            if (edge && !atEdge) {
                visits++;
                if (inField) context = "edge." + LEAVING[RANDOM.nextInt(LEAVING.length)];
                else if (left) context = visits >= 3 ? "edge.repeat" : "edge.return";
                else context = "edge." + OPENING[RANDOM.nextInt(OPENING.length)];
            } else if (core && atEdge) {
                context = "edge.approach";
            }
            if (edge && pos.equals(last)) {
                if (++idle == 60) {
                    for (var p : BlockPos.betweenClosed(pos.offset(-2, 0, -2), pos.offset(2, 1, 2))) {
                        if (owner.level().getBlockState(p).is(BlockTags.LOGS)) {
                            context = "edge.tree";
                            break;
                        }
                    }
                }
            } else idle = 0;
            last = pos;
            atEdge = edge;
            inField = core;
            if (crossing != null) context = "bridge." + crossing.name().toLowerCase(Locale.ROOT);
        }

        private static final String[] LEAVING = {"exit", "ten", "queue", "outer"};
        private static final String[] OPENING = {"enter", "welcome", "defaults", "experience"};

        void pause(Stage next) {
            if (next == Stage.OUTSIDE) left = true;
            atEdge = inField = false;
            migration = 0;
            stage = next;
            pending = 0;
        }

        void filter() {
            filtered++;
            if (pending++ == 0) batchEnd = clock + BATCH;
        }

        void advance(CocoonPulse pulse) {
            clock++;
            Stage next = pulse.stage();
            int topic = pulse.interest().ordinal();
            if (stage != next) {
                stage = next;
                schedule();
            }
            if (CocoonFeed.paper(owner).story() != org.yfao.network.WheatAd.Story.HIDDEN) {
                readingTicks++;
            }
            // 三句迁移算一次推送；中途离开或进泉立即终止。
            if (migration > 0 && (--migration == 20 || migration == 0)) {
                write("assistant", Component.translatable(KEY + (migration == 20 ? "bridge.restore" : "bridge.done")));
            }
            if (clock < nextAllowed) return;
            if (pending > 0) {
                if (clock < batchEnd) return;
                Component reason = Component.translatable(KEY + "reason." + reasons++ % 24);
                write("filter", Component.translatable(KEY + "batch", pending, reason));
                write("recommend", Component.translatable(KEY + "offer." + (topic * 3 + offers[topic]++ % 3)));
                pending = 0;
            } else if (context != null) {
                write("assistant", Component.translatable(KEY + context));
                if ("bridge.migrate".equals(context)) migration = 40;
            } else if (!announced && stage == Stage.SEALED) {
                write("assistant", Component.translatable(KEY + "profile"));
                announced = true;
            } else if (clock >= nextPush) {
                int variant = pushes[topic]++ % 6;
                if (topic == Interest.STAY.ordinal() && variant == 1) variant = pushes[topic]++ % 6;
                write("channel." + variant, Component.translatable(KEY + "push." + (topic * 6 + variant)));
            } else {
                return;
            }
            delivered++;
            nextAllowed = clock + COOLDOWN;
            schedule();
        }

        private void schedule() {
            nextPush = clock + 20 * RANDOM.nextIntBetweenInclusive(stage.minSeconds, stage.maxSeconds);
        }

        void report(int seen) {
            if (seen == 0 && delivered == 0 && filtered == 0) return;
            write("report", Component.translatable(KEY + "totals", seen + delivered, filtered,
                    filtered * 2, readingTicks / 1200, readingTicks / 20 % 60));
            write("assistant", Component.translatable(KEY + "restore"));
        }
    }
}
