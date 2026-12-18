package org.yfao.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.yfao.wol;

/** 仅向当前过桥者发可选文案编号，不传地形、聊天内容或他人记录。 */
public enum CrossingNotice implements CustomPacketPayload {
    ENTER, MIDDLE, ACROSS, AGAIN, BACK, WAIT, SPLASH, BYPASS, MIGRATE;

    public static final Type<CrossingNotice> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(wol.MODID, "crossing_notice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CrossingNotice> CODEC =
            StreamCodec.of((buf, value) -> buf.writeEnum(value), buf -> buf.readEnum(CrossingNotice.class));

    @Override
    public Type<CrossingNotice> type() {
        return TYPE;
    }
}
