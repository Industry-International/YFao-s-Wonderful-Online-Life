package org.yfao.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.yfao.network.CocoonPulse.Interest;
import org.yfao.network.WheatAd;
import org.yfao.network.WheatAd.Story;
import org.yfao.worldgen.CocoonWorldgen;

/** 每位读者一份，随路牌会话丢弃。只有找到真实麦穗并发出纸片才消耗页码。 */
final class WheatAdFeed {
    private static final int PAGE_TICKS = 60;
    private static final int SKIP_TICKS = 40;
    private static final int IDLE_TICKS = 160;
    private static final int REPLAY_DISTANCE = 6;
    private static final int FIRST_DISTANCE = 8;
    private static final int NEXT_DISTANCE = 16;

    // 每三条里第二条带货。前两次跳过依次命中教程和无广会员。
    private enum Topic {
        EXIT(Story.INTRO, Story.COORDINATES, Story.WHEAT,
                Story.REROUTE, Story.BLANK_MAP, Story.FOOTPRINTS,
                Story.EDGE, Story.PICKUP, Story.LOST,
                Story.EXIT_POLL, Story.GUIDE, Story.SHORTCUT,
                Story.TRENDING, Story.COMPASS, Story.WATERWHEELS,
                Story.EXIT_REVIEW, Story.BED_DELIVERY, Story.OLD_POST),
        SKIP(Story.TIPS, Story.PREMIUM, Story.LESSON,
                Story.SKIP_RATE, Story.SKIP_PASS, Story.RECAP,
                Story.SECRET, Story.INTENT, Story.HOPS,
                Story.LANDING, Story.BOOTS, Story.AIRTIME,
                Story.CLOSE_BUTTON, Story.BUNDLE, Story.MUTE,
                Story.HISTORY, Story.TRIAL, Story.REASON),
        PRO(Story.REVIEW, Story.CRUST, Story.BAKER,
                Story.BREAD_STUDY, Story.BREAD_PLAN, Story.BREAD_UNBOX,
                Story.BREAD_TREND, Story.BREAD_DUO, Story.BREAD_TEST),
        ANTI(Story.SUBSTITUTE, Story.TRUTH, Story.RECIPES,
                Story.BLOCK_BREAD, Story.CRUMB_FILTER, Story.BREAD_EXPOSED,
                Story.QUIT_BREAD, Story.ANTI_BADGE, Story.HIDDEN_COMMENTS);

        final Story[] stories;

        Topic(Story... stories) {
            this.stories = stories;
        }
    }

    private final int[] cardIndex = new int[Interest.values().length];
    private Interest interest = Interest.WALK;
    private boolean linked;
    private int sinceLink;
    private Topic topic = Topic.EXIT;
    private int index;
    private boolean watched;
    private int nextExit;
    private int shown;
    private WheatAd current = WheatAd.HIDDEN;
    private Story last;
    private Vec3 previous;
    private double walked;
    private int still;
    private long nextAllowed;
    private long ignoreJumpUntil;
    private boolean pending;
    private boolean replay;
    private boolean skipped;
    private Vec3 heading;
    private Vec3 pivot;

    int shown() {
        return shown;
    }

    Interest interest() {
        return interest;
    }

    void board(Interest choice) {
        interest = choice;
        linked = true;
        select(choice == Interest.REJECT || choice == Interest.BOYCOTT ? Topic.ANTI : Topic.PRO);
        skipped = false;
        replay = false;
    }

    private void select(Topic next) {
        if (topic != next) {
            topic = next;
            index = 0;
            watched = false;
        }
    }

    void knockedBack(ServerPlayer player) {
        // 服务端依据离地上升推定跳跃，击退后的短暂上升也可能触发原版起跳事件。
        ignoreJumpUntil = player.serverLevel().getGameTime() + 10;
    }

    void jump(ServerPlayer player) {
        if (current.story() == Story.HIDDEN || player.serverLevel().getGameTime() < ignoreJumpUntil
                || !inFront(player, current.stalk())) {
            return;
        }
        hide(player);
        select(Topic.SKIP);
        interest = Interest.SKIP;
        linked = true;
        skipped = true;
        pending = true;
        replay = false;
        pivot = null;
        nextAllowed = Math.max(nextAllowed, player.serverLevel().getGameTime() + SKIP_TICKS);
    }

    private void hide(ServerPlayer player) {
        if (current.story() != Story.HIDDEN) {
            current = WheatAd.HIDDEN;
            PacketDistributor.sendToPlayer(player, WheatAd.HIDDEN);
        }
    }

    void pause(ServerPlayer player) {
        hide(player);
        previous = null;
        heading = null;
        pivot = null;
        still = 0;
        replay = false;
    }

    /** 周期采样水平路程。跨区、传送和垂直位移不算翻页。 */
    void sample(ServerPlayer player, int interval) {
        ServerLevel level = player.serverLevel();
        Vec3 here = player.position();
        if (player.getAbilities().flying || player.isFallFlying() || player.isPassenger()
                || player.isInWaterOrBubble() || !level.canSeeSky(player.blockPosition().above())) {
            pause(player);
            return;
        }
        Vec3 from = previous;
        previous = here;
        if (from == null) {
            return;
        }
        Vec3 delta = here.subtract(from).multiply(1, 0, 1);
        double distance = delta.length();
        if (distance > interval || Math.abs(from.y - here.y) > 4) {
            pause(player);
            return;
        }
        if (current.story() != Story.HIDDEN && (!inFront(player, current.stalk())
                || !level.hasChunkAt(current.stalk()) || !CocoonWorldgen.isWheatTip(level.getBlockState(current.stalk())))) {
            hide(player);
        }
        if (distance > 0.04) {
            still = 0;
            walked += distance;
            trace(from, delta.scale(1 / distance), here);
        } else if (shown > 0 && player.onGround()) {
            still += interval;
        }
        if (still == IDLE_TICKS && current.story() != Story.HIDDEN && !replay) {
            watched = true;
            if (!linked) {
                interest = Interest.STAY;
            }
        }
        if (walked >= (shown == 0 ? FIRST_DISTANCE : NEXT_DISTANCE) || still >= IDLE_TICKS) {
            pending = true;
        }
        long now = level.getGameTime();
        if (!pending || now < nextAllowed || !player.onGround()) {
            return;
        }
        BlockPos stalk = findStalk(player);
        if (stalk == null) {
            nextAllowed = now + 10;
            return;
        }
        if (replay) {
            interest = Interest.BACK;
            linked = true;
        } else {
            // 保留开场、首次跳过的教程和会员，以及原路折返的原片。插播不吃掉原话题页码。
            if (!linked && still < IDLE_TICKS && topic == Topic.EXIT && walked >= NEXT_DISTANCE) {
                interest = Interest.WALK;
            }
            boolean tutorial = topic == Topic.SKIP && index < 2;
            if (!tutorial && (linked || sinceLink >= 6)) {
                last = interest.card(cardIndex[interest.ordinal()]++);
                sinceLink = 0;
                linked = false;
            } else {
                last = nextStory();
                sinceLink++;
            }
        }
        current = new WheatAd(stalk, last, replay);
        PacketDistributor.sendToPlayer(player, current);
        shown++;
        walked = 0;
        still = 0;
        skipped = false;
        replay = false;
        pending = false;
        nextAllowed = now + PAGE_TICKS;
    }

    // 看完一条就续订一轮。否则播完三条回到找出口；连续跳过则继续兜售免广告服务。
    private Story nextStory() {
        if (index > 0 && index % 3 == 0) {
            if (!watched && !skipped && topic != Topic.EXIT) {
                topic = Topic.EXIT;
                index = nextExit;
            }
            watched = false;
        }
        Story story = topic.stories[index % topic.stories.length];
        index++;
        if (topic == Topic.EXIT) {
            nextExit = (index / 3 * 3) % topic.stories.length;
        }
        return story;
    }

    // 只看实际行走轨迹，反向投影满六格才算一次折返；拐弯或走回原方向取消候选。
    private void trace(Vec3 from, Vec3 direction, Vec3 here) {
        if (heading != null && last != null && !skipped && direction.dot(heading) < -0.8) {
            if (pivot == null) {
                pivot = from;
            }
            if (pivot.subtract(here).dot(heading) < REPLAY_DISTANCE) {
                return;
            }
            pending = true;
            replay = true;
        }
        pivot = null;
        heading = direction;
    }

    private static boolean inFront(ServerPlayer player, BlockPos pos) {
        Vec3 offset = WheatAd.center(pos).subtract(player.getEyePosition());
        return offset.lengthSqr() < 81 && offset.dot(player.getLookAngle()) > 0.5;
    }

    // 只在需要新纸片时检查前方两侧有限的已加载地表，避开矢车菊和实心遮挡。
    private BlockPos findStalk(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 look = player.getLookAngle();
        if (Math.abs(look.y) > 0.6) {
            return null;
        }
        Vec3 forward = look.multiply(1, 0, 1).normalize();
        Vec3 eye = player.getEyePosition();
        for (int ahead = 5; ahead >= 3; ahead--) {
            for (int side = 0; side < 4; side++) {
                double across = ((shown + side) % 2 == 0 ? 1 : -1) * (2 + side / 2);
                BlockPos column = BlockPos.containing(eye.x + forward.x * ahead - forward.z * across,
                        eye.y, eye.z + forward.z * ahead + forward.x * across);
                if (!level.hasChunkAt(column)) {
                    continue;
                }
                BlockPos pos = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).below();
                if (Math.abs(pos.getY() - column.getY()) > 1 || !CocoonWorldgen.isWheatTip(level.getBlockState(pos))
                        || !inFront(player, pos)) {
                    continue;
                }
                var biome = level.getBiome(pos);
                if (!biome.is(CocoonWorldgen.BIOME) && !biome.is(CocoonWorldgen.EDGE)) {
                    continue;
                }
                Vec3 center = WheatAd.center(pos);
                if (center.subtract(eye).normalize().dot(look) < 0.80) {
                    continue;
                }
                if (level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS && !nearFlower(level, pos)) {
                    return pos;
                }
            }
        }
        return null;
    }

    private static boolean nearFlower(ServerLevel level, BlockPos pos) {
        for (BlockPos block : BlockPos.betweenClosed(pos.offset(-1, -2, -1), pos.offset(1, 0, 1))) {
            if (!level.hasChunkAt(block) || level.getBlockState(block).is(Blocks.CORNFLOWER)) {
                return true;
            }
        }
        return false;
    }
}
