package org.yfao.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.yfao.block.CocoonFeed;
import org.yfao.block.CocoonSignEntity;
import org.yfao.network.CocoonPulse;
import org.yfao.network.CocoonPulse.Interest;
import org.yfao.network.CocoonPulse.Stage;
import org.yfao.network.SpringSound;
import org.yfao.wol;
import org.yfao.worldgen.CocoonWorldgen;

/** 麦浪随地形，鸟的“推荐”只随当前听众。离线、换世界不续播。 */
@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class CocoonAmbience {
    private static CocoonAmbience current;
    private final LocalPlayer listener;
    private final ClientLevel level;
    private final SoundManager sounds;
    private final RandomSource random = RandomSource.create();
    private FieldSound wind;
    private FieldSound creek;
    private FieldSound lap;
    private FieldSound bird;
    private CocoonPulse previous = CocoonPulse.RESET;
    private BlockPos board = BlockPos.ZERO;
    private boolean core;
    private boolean edge;
    private boolean atWater;
    private boolean heard;
    private boolean unfinished;
    private boolean resume;
    private int cooldown;
    private int nextCall = 65;
    private int nextWild = 35;
    private int refrain;
    private int yieldTicks;
    private int pairDelay;
    private boolean extended;
    private boolean replayed;

    private CocoonAmbience(Minecraft mc) {
        listener = mc.player;
        level = mc.level;
        sounds = mc.getSoundManager();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }

    private static void reset() {
        if (current == null) return;
        current.silence();
        current = null;
    }

    private void silence() {
        if (wind != null) wind.end(sounds);
        if (creek != null) creek.end(sounds);
        if (lap != null) lap.end(sounds);
        if (bird != null) bird.end(sounds);
        wind = creek = lap = bird = null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (current != null && (mc.level != current.level || mc.player != current.listener)) reset();
        if (mc.player == null || mc.level == null || mc.level.dimension() != Level.OVERWORLD
                || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.options.getSoundSourceVolume(SoundSource.AMBIENT) == 0
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) == 0) {
            reset();
            return;
        }
        if (mc.isPaused()) return;
        if (current == null) current = new CocoonAmbience(mc);
        current.advance();
    }

    private void advance() {
        if (listener.tickCount % 5 == 0) {
            BlockPos feet = listener.blockPosition();
            var biome = level.getBiome(feet);
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING, feet.getX(), feet.getZ());
            boolean outdoors = feet.getY() >= surface - 8 && feet.getY() <= surface + 20;
            core = outdoors && biome.is(CocoonWorldgen.BIOME);
            edge = outdoors && biome.is(CocoonWorldgen.EDGE);
        }
        SpringSound spring = CocoonFeed.water(listener);
        CocoonPulse pulse = CocoonFeed.pulse(listener);
        boolean near = !spring.equals(SpringSound.NONE);
        if (!near && !core && !edge && wind == null && creek == null && lap == null && bird == null
                && pulse.stage() == Stage.RESET && previous.stage() == Stage.RESET) return;

        if (bird != null && !sounds.isActive(bird)) bird = null;
        if (yieldTicks > 0) yieldTicks--;
        if (cooldown > 0) cooldown--;
        boolean quiet = spring.quiet();
        if (quiet && !atWater) {
            resume = false;
            if (bird != null) bird.fade(0, 7);
            // 泉边首次登录没有上文，只有追过这只鸟的人才会等第三声。
            if (heard && !unfinished && pulse.stage() == Stage.SPRING) pairDelay = 18;
        }
        atWater = quiet;
        BlockPos sign = CocoonFeed.page(listener).view().board();
        if (!sign.equals(BlockPos.ZERO) && !sign.equals(board)) nextCall = 27;
        board = sign;
        if (!board.equals(BlockPos.ZERO) && level.getBlockEntity(board) instanceof CocoonSignEntity entity
                && entity.elapsed(level.getGameTime(), 0) >= 0) yieldTicks = 8;

        if (listener.tickCount % 5 == 0) mix(spring, near);
        if (quiet) {
            if (pairDelay > 0 && --pairDelay == 0) {
                sing("pair", 0.23F);
                unfinished = true;
            }
        } else if ((core || edge) && pulse.stage().active()) {
            pairDelay = 0;
            recommend(pulse);
        } else {
            pairDelay = 0;
            if (bird != null) bird.fade(0, 8);
            if (pulse.stage() == Stage.RESET && previous.stage() != Stage.RESET) {
                heard = unfinished = resume = extended = replayed = false;
                cooldown = refrain = 0;
                nextCall = 65;
            }
        }
        previous = pulse;
    }

    private void mix(SpringSound spring, boolean near) {
        Vec3 source = near ? Vec3.atBottomCenterOf(spring.water()).add(0, 0.9, 0) : null;
        double distance = near ? listener.position().distanceTo(source) : Double.MAX_VALUE;
        float flow = Mth.clamp((float) ((8 - distance) / 6), 0, 1);
        float waves = Mth.clamp((float) ((3.5 - distance) / 2.5), 0, 1);
        float field = core ? 0.18F : edge ? 0.09F : 0;
        float duck = yieldTicks > 0 ? 0.48F : 1;
        wind = FieldSound.mix(sounds, wind, "wheat", field * (1 - 0.70F * flow) * duck, null);
        creek = FieldSound.mix(sounds, creek, "creek", 0.24F * flow * duck, source);
        lap = FieldSound.mix(sounds, lap, "lap", 0.20F * waves * duck, source);
    }

    private void recommend(CocoonPulse pulse) {
        Interest interest = pulse.interest();
        boolean changed = interest != previous.interest();
        if (changed && interest == Interest.SKIP && bird != null) bird.fade(0, 3);
        if (interest != Interest.STAY) extended = false;
        if (interest != Interest.BACK) replayed = false;
        if (unfinished && pulse.sign() >= 0 && !board.equals(BlockPos.ZERO)
                && (interest == Interest.FOLLOW || interest == Interest.SPIN)) {
            if (!resume) yieldTicks = CocoonSignEntity.TURN_TICKS + 6;
            resume = true;
        }
        if (pulse.seen() > previous.seen() || changed) nextCall = 22;
        if (nextCall > 0) nextCall--;
        if (nextWild > 0) nextWild--;
        if (yieldTicks > 0 || bird != null) return;
        if (resume) {
            sing("answer", 0.27F);
            unfinished = resume = false;
            cooldown = edge ? 620 : 400;
            nextWild = 170;
            nextCall = 420 + random.nextInt(180);
            return;
        }
        if (cooldown == 0 && nextCall == 0) {
            String voice = switch (interest) {
                case REJECT -> "low";
                case BOYCOTT, SPIN -> "wheel";
                case SKIP -> "sport";
                case STAY -> extended ? "call" : "encore";
                case BACK -> replayed ? "call" : "replay";
                default -> pulse.stage() == Stage.SEALED
                        ? switch (refrain % 3) { case 1 -> "wheel"; case 2 -> "straw"; default -> "call"; }
                        : "call";
            };
            sing(voice, edge ? 0.14F : 0.26F);
            extended |= interest == Interest.STAY;
            replayed |= interest == Interest.BACK;
            heard = true;
            refrain++;
            cooldown = edge ? 620 : 400;
            nextCall = 420 + random.nextInt(180);
            nextWild = 130 + random.nextInt(90);
        } else if (nextWild == 0 && nextCall > 60 && pulse.stage() != Stage.SEALED) {
            sing("wild", edge ? 0.10F : 0.18F);
            nextWild = switch (pulse.stage()) {
                case TARGETED -> 360;
                case INTERESTED -> 250;
                default -> 140;
            } + random.nextInt(140);
        }
    }

    private void sing(String name, float gain) {
        double angle = random.nextDouble() * Math.PI * 2;
        Vec3 source = listener.position().add(4 * Math.cos(angle), 2.5, 4 * Math.sin(angle));
        bird = FieldSound.call(sounds, name, gain, source);
    }
}
