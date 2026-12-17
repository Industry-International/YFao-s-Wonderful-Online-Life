package org.yfao.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.yfao.client.EchoRockComments;
import org.yfao.wol;

/** 告知投掷者这次敲响的是哪一块回声岩。 */
@EventBusSubscriber(modid = wol.MODID, bus = EventBusSubscriber.Bus.MOD)
public record EchoStoneReplyPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<EchoStoneReplyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(wol.MODID, "echo_stone_reply"));
    private static final StreamCodec<ByteBuf, EchoStoneReplyPayload> CODEC =
            BlockPos.STREAM_CODEC.map(EchoStoneReplyPayload::new, EchoStoneReplyPayload::pos);

    @Override
    public Type<EchoStoneReplyPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, CODEC,
                (payload, context) -> EchoRockComments.openFromThrow(payload.pos()));
    }
}
