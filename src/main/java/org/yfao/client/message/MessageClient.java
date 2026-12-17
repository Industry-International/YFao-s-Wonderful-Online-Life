package org.yfao.client.message;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.lwjgl.glfw.GLFW;
import org.yfao.message.Ground;
import org.yfao.message.MessagePackets;
import org.yfao.message.MessagePackets.View;
import org.yfao.message.Phrases;
import org.yfao.wol;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class MessageClient {
    private static final KeyMapping READ = new KeyMapping("key." + wol.MODID + ".read_message",
            GLFW.GLFW_KEY_V, "key.categories.gameplay");
    private static final ResourceLocation MARK = ResourceLocation.fromNamespaceAndPath(wol.MODID,
            "textures/misc/ground_message.png");
    private static final Map<UUID, View> VISIBLE = new HashMap<>();
    private static List<View> nearby = List.of();

    private MessageClient() {}

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.register(READ);
        MessagePackets.listen(MessageClient::receive);
    }

    @SubscribeEvent
    public static void hud(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(wol.MODID, "read_message"), (gui, delta) -> {
            var mc = Minecraft.getInstance();
            if (mc.screen != null || mc.options.hideGui || nearby.isEmpty()) {
                return;
            }
            int mid = gui.guiWidth() / 2;
            int y = gui.guiHeight() - 96;
            var hint = Phrases.label("prompt", READ.getTranslatedKeyMessage());
            int half = mc.font.width(hint) / 2 + 15;
            gui.fill(mid - half, y - 4, mid + half, y + 13, 0xb016100c);
            gui.fill(mid - half, y + 12, mid + half, y + 13, 0x99e1a354);
            gui.drawCenteredString(mc.font, hint, mid, y, 0xfff7ddb0);
        });
    }

    private static void receive(MessagePackets.Sync packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().toString().equals(packet.dimension())) {
            return;
        }
        switch (packet.mode()) {
            case UPSERT -> packet.views().forEach(view -> VISIBLE.put(view.id(), view));
            case REMOVE -> packet.views().forEach(view -> VISIBLE.remove(view.id()));
            case WRITE -> mc.setScreen(new MessageWriter(packet.views().getFirst().id()));
            case MINE -> mc.setScreen(new MessageScreen(packet.mode(), packet.views()));
        }
    }

    @SubscribeEvent
    public static void unload(ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            ChunkPos chunk = event.getChunk().getPos();
            VISIBLE.values().removeIf(v -> new ChunkPos(v.ground().pos()).equals(chunk));
        }
    }

    @SubscribeEvent
    public static void leaveLevel(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            VISIBLE.clear();
            nearby = List.of();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        VISIBLE.clear();
        nearby = List.of();
    }

    static View current(UUID id) {
        return VISIBLE.get(id);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || mc.level == null || player.isSpectator() || !player.isAlive()) {
            nearby = List.of();
            return;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        nearby = VISIBLE.values().stream().filter(v -> v.ground().reachable(player, Ground.READ_DISTANCE))
                .sorted(Comparator.comparingDouble(v -> {
                    Vec3 to = v.ground().center().subtract(eye);
                    return 1 - look.dot(to.normalize()) + to.length() * 0.06;
                })).toList();
        while (READ.consumeClick()) {
            if (mc.screen == null && !nearby.isEmpty()) {
                mc.setScreen(MessageScreen.read(nearby));
            }
        }
        if (player.tickCount % 8 == 0) {
            for (View view : VISIBLE.values()) {
                Vec3 p = view.ground().center();
                if (player.distanceToSqr(p) < 100 && mc.level.random.nextFloat() < 0.35F) {
                    mc.level.addParticle(ParticleTypes.SMALL_FLAME, p.x + (mc.level.random.nextDouble() - 0.5)
                            * view.ground().width(), p.y + 0.03, p.z, 0, 0.01, 0);
                }
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || VISIBLE.isEmpty()) {
            return;
        }
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        var stack = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.entityTranslucentEmissive(MARK, false);
        var vertices = buffers.getBuffer(type);
        double time = (mc.level.getGameTime() % 24000) + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (View entry : VISIBLE.values()) {
            Ground g = entry.ground();
            Vec3 offset = g.center().subtract(camera);
            if (offset.lengthSqr() > 32 * 32) {
                continue;
            }
            stack.pushPose();
            stack.translate(offset.x, offset.y, offset.z);
            float w = (float) g.width() / 2;
            float d = (float) g.depth() / 2;
            // 四段依次变亮，光泽沿笔画掠过；相邻段共享色值，避免明暗接缝。
            double phase = time * Math.PI / 40 + g.pos().getX();
            for (int part = 0; part < 4; part++) {
                float left = part / 4.0F;
                float right = (part + 1) / 4.0F;
                int a = (int) (211 + 43 * Math.sin(phase - left * 5));
                int b = (int) (211 + 43 * Math.sin(phase - right * 5));
                vertex(vertices, stack.last(), (2 * left - 1) * w, -d, left, 0, a);
                vertex(vertices, stack.last(), (2 * left - 1) * w, d, left, 1, a);
                vertex(vertices, stack.last(), (2 * right - 1) * w, d, right, 1, b);
                vertex(vertices, stack.last(), (2 * right - 1) * w, -d, right, 0, b);
            }
            stack.popPose();
        }
        buffers.endBatch(type);
    }

    private static void vertex(VertexConsumer out, com.mojang.blaze3d.vertex.PoseStack.Pose pose,
                               float x, float z, float u, float v, int alpha) {
        out.addVertex(pose, x, 0, z).setColor(255, 255, 255, alpha).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0, 1, 0);
    }
}
