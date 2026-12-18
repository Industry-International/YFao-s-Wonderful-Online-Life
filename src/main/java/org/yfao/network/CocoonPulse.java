package org.yfao.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.yfao.network.WheatAd.Story;
import org.yfao.wol;

/** 只同步读者自己的推荐进度，不传聊天正文。离田暂停，林泉结算，离线不保存。 */
public record CocoonPulse(Stage stage, Interest interest, int sign, int seen) implements CustomPacketPayload {
    public enum Stage {
        OUTSIDE(0, 0, 0), INTRO(0, 45, 70), INTERESTED(30, 30, 50),
        TARGETED(65, 20, 35), SEALED(100, 15, 25), SPRING(0, 0, 0), RESET(0, 0, 0);

        public final int percent;
        public final int minSeconds;
        public final int maxSeconds;

        Stage(int percent, int minSeconds, int maxSeconds) {
            this.percent = percent;
            this.minSeconds = minSeconds;
            this.maxSeconds = maxSeconds;
        }

        public boolean active() {
            return minSeconds > 0;
        }

        /** 按实际送达的纸片数和不同天然路口数取进度较快的一项。 */
        public static Stage of(int seen, int stops, boolean interacted) {
            if (seen >= 12 || stops >= 3) return SEALED;
            if (seen >= 7 || stops >= 2) return TARGETED;
            return seen >= 3 || interacted ? INTERESTED : INTRO;
        }
    }

    /** 每种行为独立轮换三张纸片，路牌、聊天栏仅共用话题。 */
    public enum Interest {
        FOLLOW(Story.CRUMBS, Story.TOASTER, Story.SLICES),
        REJECT(Story.RICE, Story.DETOX, Story.WHEATLESS),
        SKIP(Story.SPRING_SOLES, Story.SKIP_CLUB, Story.CROUCH),
        STAY(Story.BENCH, Story.STILLNESS, Story.SLOW_FEED),
        BACK(Story.RETURN_FARE, Story.REUNION, Story.LOOP),
        SPIN(Story.NORTH, Story.AXLE, Story.CHOICE),
        WALK(Story.SHOES, Story.STEP_COUNT, Story.ROAD_END),
        BOYCOTT(Story.PETITION, Story.PROTEST, Story.BLACKLIST);

        private final Story[] cards;

        Interest(Story... cards) {
            this.cards = cards;
        }

        public Story card(int index) {
            return cards[index % cards.length];
        }
    }

    public static final CocoonPulse RESET = new CocoonPulse(Stage.RESET, Interest.WALK, -1, 0);
    public static final Type<CocoonPulse> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "cocoon_pulse"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CocoonPulse> CODEC = StreamCodec.ofMember(
            CocoonPulse::write, buf -> new CocoonPulse(buf.readEnum(Stage.class), buf.readEnum(Interest.class),
                    buf.readVarInt(), buf.readVarInt()));

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeEnum(stage);
        buf.writeEnum(interest);
        buf.writeVarInt(sign);
        buf.writeVarInt(seen);
    }

    @Override
    public Type<CocoonPulse> type() {
        return TYPE;
    }
}
