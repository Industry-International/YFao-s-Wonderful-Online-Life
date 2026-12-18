package org.yfao.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.yfao.wol;

/** 发给当前读者的单块牌视图。时间均为世界游戏刻，客户端只做展示。 */
public record CocoonView(BlockPos board, Headline headline, long arrived, long refreshUntil)
        implements CustomPacketPayload {
    public enum Headline {
        ADS, BREAD, BENEFITS, RISKS, LOVE, HATE
    }

    public static final CocoonView CLEAR = new CocoonView(BlockPos.ZERO, Headline.ADS, 0, 0);
    public static final Type<CocoonView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "cocoon_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CocoonView> CODEC = StreamCodec.ofMember(
            CocoonView::write, buf -> new CocoonView(buf.readBlockPos(), buf.readEnum(Headline.class),
                    buf.readLong(), buf.readLong()));

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(board);
        buf.writeEnum(headline);
        buf.writeLong(arrived);
        buf.writeLong(refreshUntil);
    }

    @Override
    public Type<CocoonView> type() {
        return TYPE;
    }

    public boolean voting() {
        return headline == Headline.LOVE || headline == Headline.HATE;
    }
}
