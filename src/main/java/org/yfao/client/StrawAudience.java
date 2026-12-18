package org.yfao.client;

import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.yfao.block.CocoonFeed;
import org.yfao.block.StrawFriendBlock;
import org.yfao.block.StrawFriendEntity;
import org.yfao.network.CocoonPulse.Interest;
import org.yfao.network.CocoonPulse.Stage;
import org.yfao.wol;

/** 每个客户端只保存自己的短动作。位置由已加载的天然底座决定，不向服务器发视线、按键或物品数据。 */
@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class StrawAudience {
    private static final Set<Item> PROPS = Set.of(Items.BREAD, Items.COBBLESTONE, Items.WHEAT, Items.APPLE,
            Items.CARROT, Items.STICK, Items.DIAMOND, Items.TORCH, Items.POPPY, Items.WHEAT_SEEDS);
    private static StrawAudience audience;
    private final LocalPlayer player;
    private final Set<BlockPos> visited = new LinkedHashSet<>();
    private BlockPos nearest;
    private Visit visit;
    private Take last;
    private Take earlier;
    private int record;
    private boolean invited;

    private StrawAudience(LocalPlayer player) {
        this.player = player;
    }

    static Visit at(BlockPos pos) {
        return audience != null && audience.visit != null && audience.visit.pos.equals(pos) ? audience.visit : null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        audience = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator()
                || player.level().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            audience = null;
            return;
        }
        if (mc.isPaused()) return;
        Stage stage = CocoonFeed.pulse(player).stage();
        if (stage == Stage.SPRING || stage == Stage.RESET || CocoonFeed.water(player).quiet()) {
            audience = null;
            return;
        }
        if (audience == null || audience.player != player) audience = new StrawAudience(player);
        audience.advance(stage.active(), mc.screen == null);
    }

    // 路口相隔 64 格，只查已加载区块的方块实体索引，每五刻最多九个区块。
    private BlockPos find() {
        BlockPos feet = player.blockPosition();
        double best = 12 * 12;
        BlockPos found = null;
        for (int x = (feet.getX() - 12) >> 4; x <= (feet.getX() + 12) >> 4; x++) {
            for (int z = (feet.getZ() - 12) >> 4; z <= (feet.getZ() + 12) >> 4; z++) {
                if (!(player.level().getChunk(x, z, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) continue;
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    if (!(entry.getValue() instanceof StrawFriendEntity friend) || friend.isRemoved()
                            || !friend.getBlockState().getValue(StrawFriendBlock.NATURAL)) continue;
                    double d = entry.getKey().distToCenterSqr(player.position());
                    if (d < best) {
                        best = d;
                        found = entry.getKey();
                    }
                }
            }
        }
        return found;
    }

    private void advance(boolean active, boolean watching) {
        if (!active) nearest = null;
        else if (player.tickCount % 5 == 0) nearest = find();
        if (visit != null && !visit.pos.equals(nearest)) {
            if (visit.fresh) {
                earlier = last;
                last = visit.take;
            }
            visit = null;
        }
        if (nearest == null || !active || !nearest.closerToCenterThan(player.position(), 12)) return;
        if (!(player.level().getBlockEntity(nearest) instanceof StrawFriendEntity anchor)
                || !anchor.getBlockState().getValue(StrawFriendBlock.NATURAL)) {
            nearest = null;
            return;
        }
        if (visit == null) {
            boolean fresh = visited.add(nearest);
            if (visited.size() > 64) visited.remove(visited.iterator().next());
            visit = new Visit(nearest, fresh);
        }
        visit.tick(watching);
    }

    private enum Gesture { DUCK, JUMP }

    /** 保留一组最多三拍的间隔，长时间发呆不计入演出时长。 */
    private static final class Take {
        private final int[] beats = new int[3];
        private int count;
        private int previous;
        private Gesture gesture;
        private Item item = Items.AIR;

        void beat(Gesture action, int time) {
            if (count != 0 && (action != gesture || count == beats.length)) return;
            gesture = action;
            beats[count] = count == 0 ? 0 : beats[count - 1] + Math.clamp(time - previous, 8, 32);
            count++;
            previous = time;
        }

        boolean repeats(Take other) {
            return other != null && (item != Items.AIR && item == other.item
                    || gesture != null && gesture == other.gesture);
        }
    }

    /** 一次靠近只表演一次；移开目光重置连续计时，牌子给旁观者留出绕到背面的时间。 */
    final class Visit {
        private static final int HESITATION_TICKS = 14;
        final BlockPos pos;
        final boolean fresh;
        private final Take take = new Take();
        private final Vec3 head;
        private final Direction front;
        private final AABB eyes;
        private final int verdict;
        private final Interest topic;
        private final Take script;
        private boolean sneaking;
        private boolean jumping;
        private boolean started;
        private boolean matched;
        private int clock;
        private int refresh;
        private long lastFlip;
        int age;
        int reveal;
        int previousReveal;
        int tilt;
        int previousTilt;
        int watched;
        int shown;
        int remaining;
        int best;
        int flip;
        int hide;
        int tuck;
        boolean wrong;
        Item prop = Items.AIR;

        Visit(BlockPos pos, boolean fresh) {
            this.pos = pos;
            this.fresh = fresh;
            head = Vec3.atBottomCenterOf(pos).add(0, 2.02, 0);
            front = player.level().getBlockState(pos).getValue(StrawFriendBlock.FACING);
            eyes = AABB.ofSize(head, 0.88, 0.85, 0.88);
            topic = CocoonFeed.pulse(player).interest();
            script = fresh ? last : null;
            // 三拍之间可能隔很久，演完最后一拍再点头或露馅。
            int lastBeat = script == null || script.count == 0 ? 0 : script.beats[script.count - 1];
            verdict = script != null && script.repeats(earlier) ? Math.max(46, lastBeat + 28) : -1;
            if (script != null) prop = script.item;
        }

        private boolean looking() {
            Vec3 eye = player.getEyePosition();
            if (head.distanceToSqr(eye) > 49 || eye.subtract(head).dot(Vec3.atLowerCornerOf(front.getNormal())) <= 0) {
                return false;
            }
            if (eyes.clip(eye, eye.add(player.getLookAngle().scale(7))).isEmpty()) return false;
            var hit = player.level().clip(new ClipContext(eye, head, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player));
            return hit.getBlockPos().equals(pos.above(2)) || hit.getBlockPos().equals(pos.above());
        }

        private void rustle() {
            player.level().playLocalSound(pos, SoundEvents.GRASS_HIT, SoundSource.AMBIENT, 0.27F, 0.83F, false);
        }

        void tick(boolean watching) {
            clock++;
            boolean gaze = watching && looking();
            watched = gaze ? watched + 1 : 0;
            previousTilt = tilt;
            tilt = gaze ? Math.min(45, tilt + 1) : Math.max(0, tilt - 3);
            previousReveal = reveal;
            record = Math.max(record, watched);
            best = record / 20;
            if (!invited && watched >= 25 && watched < 160 && pos.closerToCenterThan(player.position(), 3.7)) {
                invited = CocoonChat.invite(player);
            }
            if (watched >= 160) {
                if (watched == 160) rustle();
                shown = watched / 20;
                remaining = 110;
            } else if (remaining > 0) remaining--;
            if (remaining > 0) reveal = Math.min(16, reveal + 1);
            else if (reveal > 0) reveal--;

            var view = CocoonFeed.page(player).view();
            if (view.refreshUntil() > lastFlip && view.refreshUntil() > player.level().getGameTime()
                    && view.board().closerThan(pos, 8)) {
                lastFlip = view.refreshUntil();
                refresh = 55;
                rustle();
            }
            if (refresh > 0) {
                refresh--;
                flip = 55 - refresh;
            } else flip = 0;

            Item held = player.getMainHandItem().getItem();
            boolean crouch = player.isShiftKeyDown();
            boolean jump = player.input.jumping;
            if (watching) {
                if (crouch && !sneaking) take.beat(Gesture.DUCK, clock);
                if (jump && !jumping) take.beat(Gesture.JUMP, clock);
                if (PROPS.contains(held) && (take.item == Items.AIR || take.count == 0)) take.item = held;
            }
            sneaking = crouch;
            jumping = jump;
            if (!fresh) return;
            // 不在背后把戏演完。看见上半身或近身经过时，才开始下一拍。
            if (!started && watching && (gaze || pos.closerToCenterThan(player.position(), 4)
                    || player.getLookAngle().dot(head.subtract(player.getEyePosition()).normalize()) > 0.86)) {
                started = true;
            }
            if (!started) return;
            age++;
            if (age == 8 && (script != null || topic == Interest.SKIP)) rustle();
            if (topic == Interest.REJECT || topic == Interest.BOYCOTT) {
                prop = Items.BREAD;
                hide = Math.min(38, Math.max(0, age - 17));
                return;
            }
            if (age == verdict) {
                matched = (prop == Items.AIR || prop == held)
                        && (script.gesture == null || script.gesture == take.gesture);
                wrong = !matched;
            }
            if (wrong && age >= verdict + HESITATION_TICKS && (tuck > 0 || !gaze)) {
                if (tuck == 0) rustle();
                tuck = Math.min(32, tuck + 1);
            }
        }

        float beat(boolean jump, float partial) {
            if (age == 0) return 0;
            if (jump && topic == Interest.SKIP) return StrawFriendRenderer.pulse(age + partial, 10, 19);
            if (script == null || script.gesture != (jump ? Gesture.JUMP : Gesture.DUCK)) return 0;
            float value = 0;
            for (int i = 0; i < script.count; i++) {
                value = Math.max(value, StrawFriendRenderer.pulse(age + partial, 10 + script.beats[i], jump ? 14 : 11));
            }
            return value;
        }

        // 先僵一拍；只算猜错后连续被盯住的时间。开始藏东西后，即使重新对视也不再冒汗。
        float sweatTime(float partial) {
            if (!wrong || tuck != 0 || watched == 0) return 0;
            return Math.max(0, Math.min(age - verdict, watched - 1) + partial - HESITATION_TICKS);
        }

        float flinch(float partial) {
            return wrong ? StrawFriendRenderer.pulse(age + partial, verdict, 10) : 0;
        }

        float nod(float partial) {
            return matched ? StrawFriendRenderer.pulse(age + partial, verdict + 2, 15) : 0;
        }

        float lift(float partial) {
            if (age == 0 || prop == Items.AIR) return 0;
            int release = Math.max(58, verdict + 12);
            return StrawFriendRenderer.ease((age + partial - 3) / 13)
                    * (wrong || hide > 0 ? 1 : 1 - StrawFriendRenderer.ease((age + partial - release) / 15));
        }

        boolean bothHands() {
            return topic == Interest.BOYCOTT;
        }
    }
}
