package org.yfao.message;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.yfao.message.MessageBook.Entry;
import org.yfao.message.MessagePackets.Action;
import org.yfao.message.MessagePackets.Command;
import org.yfao.message.MessagePackets.Mode;
import org.yfao.message.MessagePackets.Sync;
import org.yfao.wol;

/** 地面谏言的服务端入口。区块分段记录首次探索，谏言本身不占用方块。 */
public final class GroundMessages {
    public static final DeferredItem<Item> STYLUS = wol.ITEMS.register("message_stylus", Stylus::new);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, wol.MODID);
    private static final Supplier<AttachmentType<List<Integer>>> VISITED = ATTACHMENTS.register("message_sections",
            () -> AttachmentType.builder(() -> List.<Integer>of()).serialize(Codec.INT.listOf()).build());

    private record Draft(UUID id, String dimension, Ground site, long expires) {}
    private static final Map<ServerPlayer, Draft> DRAFTS = new WeakHashMap<>();

    private GroundMessages() {}

    public static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        bus.addListener(MessagePackets::register);
        bus.addListener(GroundMessages::creative);
        NeoForge.EVENT_BUS.addListener(GroundMessages::tick);
        NeoForge.EVENT_BUS.addListener(GroundMessages::watch);
    }

    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(STYLUS.get());
        }
    }

    private static final class Stylus extends Item {
        Stylus() {
            super(new Properties().stacksTo(1));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context,
                                    List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
            lines.add(Phrases.label("hint").withStyle(net.minecraft.ChatFormatting.GRAY));
        }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            if (context.getPlayer() instanceof ServerPlayer player) {
                if (player.isShiftKeyDown()) {
                    mine(player);
                } else if (context.getClickedFace() == Direction.UP) {
                    begin(player, context.getClickedPos(), context.getClickLocation());
                } else {
                    notice(player, "bad_ground");
                }
            }
            return InteractionResult.sidedSuccess(context.getLevel().isClientSide);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!player.isShiftKeyDown()) {
                return InteractionResultHolder.pass(player.getItemInHand(hand));
            }
            if (player instanceof ServerPlayer serverPlayer) {
                mine(serverPlayer);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }

    private static void notice(ServerPlayer player, String key) {
        player.displayClientMessage(Phrases.label(key), true);
    }

    private static boolean canWrite(ServerPlayer player, Ground site) {
        var level = player.serverLevel();
        return player.isAlive() && player.isHolding(STYLUS.get()) && player.mayBuild() && !player.isSpectator()
                && level.hasChunkAt(site.pos()) && level.mayInteract(player, site.pos())
                && site.reachable(player, player.blockInteractionRange() + 0.5);
    }

    private static void begin(ServerPlayer player, BlockPos pos, Vec3 hit) {
        var level = player.serverLevel();
        var site = Ground.at(level, pos, hit).orElse(null);
        if (site == null || !canWrite(player, site)) {
            notice(player, "bad_ground");
            return;
        }
        var book = MessageBook.get(level.getServer());
        if (book.by(player.getUUID()).size() >= MessageBook.AUTHOR_LIMIT) {
            notice(player, "limit");
            return;
        }
        if (!book.allowed(level, site, false)) {
            notice(player, "occupied");
            return;
        }
        var draft = new Draft(UUID.randomUUID(), MessageBook.dimension(level), site, level.getGameTime() + 2400);
        DRAFTS.put(player, draft);
        var view = new MessagePackets.View(draft.id, site, new Phrases.Text("", "", ""), 0, 0, true);
        PacketDistributor.sendToPlayer(player, new Sync(Mode.WRITE, draft.dimension, List.of(view)));
    }

    private static void mine(ServerPlayer player) {
        var level = player.serverLevel();
        var views = MessageBook.get(level.getServer()).by(player.getUUID()).stream()
                .map(e -> e.view(player.getUUID())).toList();
        PacketDistributor.sendToPlayer(player, new Sync(Mode.MINE, MessageBook.dimension(level), views));
    }

    private static void post(ServerPlayer player, MessageBook book, Action packet) {
        var level = player.serverLevel();
        Draft draft = DRAFTS.remove(player);
        if (draft == null || !draft.id.equals(packet.id()) || !draft.dimension.equals(MessageBook.dimension(level))
                || draft.expires < level.getGameTime() || !packet.text().valid()
                || !canWrite(player, draft.site) || !supported(level, draft.site)) {
            notice(player, "bad_ground");
            return;
        }
        if (book.by(player.getUUID()).size() >= MessageBook.AUTHOR_LIMIT) {
            notice(player, "limit");
            return;
        }
        if (!book.allowed(level, draft.site, false)) {
            notice(player, "occupied");
            return;
        }
        broadcast(level, book.add(level, draft.site, player.getUUID(), packet.text()), Mode.UPSERT);
        notice(player, "written");
    }

    static void handle(ServerPlayer player, Action packet) {
        if (player.isSpectator() || !player.isAlive()) {
            return;
        }
        var level = player.serverLevel();
        var server = level.getServer();
        var book = MessageBook.get(server);
        if (packet.command() == Command.POST) {
            post(player, book, packet);
            return;
        }
        var e = book.find(packet.id());
        if (e == null) {
            return;
        }
        if (packet.command() == Command.DELETE) {
            if (player.isHolding(STYLUS.get()) && player.getUUID().equals(e.author)) {
                var target = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(e.dimension)));
                book.remove(e);
                if (target != null) {
                    broadcast(target, e, Mode.REMOVE);
                }
                mine(player);
            }
            return;
        }
        if (!MessageBook.dimension(level).equals(e.dimension) || !level.hasChunkAt(e.ground.pos())
                || !e.ground.reachable(player, Ground.READ_DISTANCE) || !supported(level, e.ground)) {
            return;
        }
        boolean positive = packet.command() == Command.POSITIVE;
        if (!book.vote(e, player.getUUID(), positive)) {
            return;
        }
        broadcast(level, e, Mode.UPSERT);
        notice(player, "rated");
        if (e.author != null) {
            ServerPlayer author = server.getPlayerList().getPlayer(e.author);
            if (author != null) {
                boolean healed = positive && author.isAlive() && !author.isSpectator()
                        && author.getHealth() < author.getMaxHealth() && book.takeHeal(e.author, server.overworld().getGameTime());
                if (healed) {
                    author.heal(2.0F);
                }
                notice(author, healed ? "healed" : positive ? "received_up" : "received_down");
            }
        }
    }

    private static void broadcast(ServerLevel level, Entry e, Mode mode) {
        var chunk = new ChunkPos(e.ground.pos());
        for (var viewer : level.getChunkSource().chunkMap.getPlayers(chunk, false)) {
            send(viewer, e, mode);
        }
    }

    private static void send(ServerPlayer player, Entry e, Mode mode) {
        PacketDistributor.sendToPlayer(player, new Sync(mode, e.dimension, List.of(e.view(player.getUUID()))));
    }

    private static boolean supported(ServerLevel level, Ground site) {
        return Ground.at(level, site.pos(), site.center()).filter(site::equals).isPresent();
    }

    private static void watch(ChunkWatchEvent.Sent event) {
        var level = event.getLevel();
        var book = MessageBook.get(level.getServer());
        for (Entry e : List.copyOf(book.in(level, event.getPos()))) {
            if (supported(level, e.ground)) {
                send(event.getPlayer(), e, Mode.UPSERT);
            } else {
                book.remove(e);
                broadcast(level, e, Mode.REMOVE);
            }
        }
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) {
            return;
        }
        var level = player.serverLevel();
        var book = MessageBook.get(level.getServer());
        if (player.tickCount % 20 == 0) {
            // 只复核玩家周围九个区块中已有的刻痕，不遍历地面方块。
            var here = player.chunkPosition();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (var e : List.copyOf(book.in(level, new ChunkPos(here.x + dx, here.z + dz)))) {
                        if (level.hasChunkAt(e.ground.pos()) && !supported(level, e.ground)) {
                            book.remove(e);
                            broadcast(level, e, Mode.REMOVE);
                        }
                    }
                }
            }
        }
        if (player.onGround() && player.tickCount % 5 == 0) {
            explore(level, book, player.blockPosition());
        }
    }

    static void explore(ServerLevel level, MessageBook book, BlockPos feet) {
        if (!level.hasChunkAt(feet)) {
            return;
        }
        var chunk = level.getChunkAt(feet);
        int section = SectionPos.blockToSectionCoord(feet.getY());
        var visited = chunk.getData(VISITED);
        if (visited.contains(section)) {
            return;
        }
        // 所有玩家共享抽取记录，未命中也标记；卸载和重启不重新掷骰。
        var updated = new ArrayList<>(visited);
        updated.add(section);
        chunk.setData(VISITED, List.copyOf(updated));
        chunk.setUnsaved(true);
        var random = level.getRandom();
        if (random.nextInt(20) != 0) {
            return;
        }
        for (int i = 0; i < 12; i++) {
            var column = feet.offset(random.nextInt(11) - 5, 0, random.nextInt(11) - 5);
            if (!level.hasChunkAt(column) || !level.getWorldBorder().isWithinBounds(column)
                    || SectionPos.blockToSectionCoord(column.getX()) != chunk.getPos().x
                    || SectionPos.blockToSectionCoord(column.getZ()) != chunk.getPos().z) {
                continue;
            }
            for (int dy : new int[]{-1, 0, -2, 1, -3}) {
                var pos = column.above(dy);
                Ground site = Ground.at(level, pos, Vec3.atCenterOf(pos)).orElse(null);
                if (site != null && book.allowed(level, site, true)) {
                    var words = MessageScene.at(level, site).choose(random);
                    broadcast(level, book.add(level, site, null, words), Mode.UPSERT);
                    return;
                }
            }
        }
    }
}
