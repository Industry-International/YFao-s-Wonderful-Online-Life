package org.yfao.message;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.yfao.wol;

/** 只同步匿名视图；客户端没有提交票数、作者、回血量或自由文本的接口。 */
public final class MessagePackets {
    private static Consumer<Sync> receiver = packet -> {};

    private MessagePackets() {}

    public static void listen(Consumer<Sync> client) {
        receiver = client;
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var channel = event.registrar("1");
        channel.playToClient(Sync.TYPE, StreamCodec.ofMember(Sync::write, Sync::read),
                (packet, context) -> receiver.accept(packet));
        channel.playToServer(Action.TYPE, StreamCodec.ofMember(Action::write, Action::read),
                (packet, context) -> GroundMessages.handle((ServerPlayer) context.player(), packet));
    }

    public enum Mode { UPSERT, REMOVE, WRITE, MINE }
    public enum Command { POST, POSITIVE, NEGATIVE, DELETE }

    private static Phrases.Text readText(RegistryFriendlyByteBuf buf) {
        return new Phrases.Text(buf.readUtf(32), buf.readUtf(32), buf.readUtf(32));
    }

    private static void writeText(RegistryFriendlyByteBuf buf, Phrases.Text text) {
        buf.writeUtf(text.first(), 32).writeUtf(text.link(), 32).writeUtf(text.second(), 32);
    }

    public record View(UUID id, Ground ground, Phrases.Text text, int useful, int useless, boolean locked) {
        private static View read(RegistryFriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            Ground site = new Ground(buf.readBlockPos(), buf.readVec3(), buf.readDouble(), buf.readDouble());
            return new View(id, site, readText(buf), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeBlockPos(ground.pos());
            buf.writeVec3(ground.center());
            buf.writeDouble(ground.width());
            buf.writeDouble(ground.depth());
            writeText(buf, text);
            buf.writeVarInt(useful).writeVarInt(useless).writeBoolean(locked);
        }
    }

    public record Sync(Mode mode, String dimension, List<View> views) implements CustomPacketPayload {
        static final Type<Sync> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(wol.MODID, "message_sync"));

        @Override
        public Type<Sync> type() {
            return TYPE;
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeEnum(mode);
            buf.writeUtf(dimension);
            buf.writeVarInt(views.size());
            views.forEach(view -> view.write(buf));
        }

        private static Sync read(RegistryFriendlyByteBuf buf) {
            Mode mode = buf.readEnum(Mode.class);
            String dimension = buf.readUtf();
            int count = buf.readVarInt();
            if (count < 0 || count > MessageBook.AUTHOR_LIMIT) {
                throw new IllegalArgumentException("Invalid message count");
            }
            var items = new java.util.ArrayList<View>(count);
            for (int i = 0; i < count; i++) {
                items.add(View.read(buf));
            }
            return new Sync(mode, dimension, items);
        }
    }

    public record Action(Command command, UUID id, Phrases.Text text) implements CustomPacketPayload {
        static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(wol.MODID, "message_action"));

        public Action(Command command, UUID id) {
            this(command, id, null);
        }

        @Override
        public Type<Action> type() {
            return TYPE;
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeEnum(command);
            buf.writeUUID(id);
            if (command == Command.POST) {
                writeText(buf, text);
            }
        }

        private static Action read(RegistryFriendlyByteBuf buf) {
            Command command = buf.readEnum(Command.class);
            return new Action(command, buf.readUUID(), command == Command.POST ? readText(buf) : null);
        }
    }
}
