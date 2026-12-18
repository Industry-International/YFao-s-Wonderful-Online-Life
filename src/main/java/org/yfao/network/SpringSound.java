package org.yfao.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.yfao.wol;

/** 仅在附近水面或净区边界变化时发给本人。旧客户端无需接收，不下发种子。 */
public record SpringSound(BlockPos water, boolean quiet) implements CustomPacketPayload {
    public static final SpringSound NONE = new SpringSound(BlockPos.ZERO, false);
    public static final Type<SpringSound> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "spring_sound"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpringSound> CODEC = StreamCodec.ofMember(
            SpringSound::write, buf -> new SpringSound(buf.readBlockPos(), buf.readBoolean()));

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeBlockPos(water);
        buf.writeBoolean(quiet);
    }

    @Override
    public Type<SpringSound> type() {
        return TYPE;
    }
}
