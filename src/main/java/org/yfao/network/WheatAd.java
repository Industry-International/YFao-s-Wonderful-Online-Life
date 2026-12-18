package org.yfao.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.yfao.wol;

/** 发给单个读者的麦穗纸片；位置为高秆麦上半株，正文在本地翻译。 */
public record WheatAd(BlockPos stalk, Story story, boolean replay) implements CustomPacketPayload {
    public enum Story {
        HIDDEN,
        INTRO, COORDINATES, WHEAT, EDGE, PICKUP, LOST,
        TIPS, PREMIUM, LESSON, SECRET, INTENT, HOPS,
        REVIEW, SUBSTITUTE, BAKER, TRUTH, CRUST, RECIPES,
        REROUTE, BLANK_MAP, FOOTPRINTS, EXIT_POLL, GUIDE, SHORTCUT,
        TRENDING, COMPASS, WATERWHEELS, EXIT_REVIEW, BED_DELIVERY, OLD_POST,
        SKIP_RATE, SKIP_PASS, RECAP, LANDING, BOOTS, AIRTIME,
        CLOSE_BUTTON, BUNDLE, MUTE, HISTORY, TRIAL, REASON,
        BREAD_STUDY, BREAD_PLAN, BREAD_UNBOX, BREAD_TREND, BREAD_DUO, BREAD_TEST,
        BLOCK_BREAD, CRUMB_FILTER, BREAD_EXPOSED, QUIT_BREAD, ANTI_BADGE, HIDDEN_COMMENTS,
        CRUMBS, TOASTER, SLICES,
        RICE, DETOX, WHEATLESS,
        SPRING_SOLES, SKIP_CLUB, CROUCH,
        BENCH, STILLNESS, SLOW_FEED,
        RETURN_FARE, REUNION, LOOP,
        NORTH, AXLE, CHOICE,
        SHOES, STEP_COUNT, ROAD_END,
        PETITION, PROTEST, BLACKLIST
    }

    public static final WheatAd HIDDEN = new WheatAd(BlockPos.ZERO, Story.HIDDEN, false);

    /** 让选址射线与客户端看到的纸片使用同一穗尖高度。 */
    public static Vec3 center(BlockPos stalk) {
        return Vec3.atCenterOf(stalk).add(0, 1.40, 0);
    }

    public static final Type<WheatAd> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "wheat_ad"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WheatAd> CODEC = StreamCodec.ofMember(
            WheatAd::write, buf -> new WheatAd(buf.readBlockPos(), buf.readEnum(Story.class), buf.readBoolean()));

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(stalk);
        buf.writeEnum(story);
        buf.writeBoolean(replay);
    }

    @Override
    public Type<WheatAd> type() {
        return TYPE;
    }
}
