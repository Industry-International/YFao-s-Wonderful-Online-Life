package org.yfao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.yfao.block.EchoRockBlock;
import org.yfao.wol;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class EchoRockComments {
    private static final double CLOSE_DISTANCE_SQUARED = 8 * 8;
    private static final int TEXT_WIDTH = 124;
    private static final String COMMENT_KEY = "comment.yfaos_wonderful_online_life.echo_rock.";

    private static ClientLevel openLevel;
    private static BlockPos openPos;
    private static boolean handledPress;

    private EchoRockComments() {}

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        Minecraft client = Minecraft.getInstance();
        if (handledPress || client.level == null || client.player == null || event.getEntity() != client.player
                || event.getHand() != InteractionHand.MAIN_HAND || client.player.isSpectator()
                || !(client.level.getBlockState(event.getPos()).getBlock() instanceof EchoRockBlock)) {
            return;
        }

        handledPress = client.options.keyUse.isDown();
        if (client.level == openLevel && event.getPos().equals(openPos)) {
            close();
        } else {
            openLevel = client.level;
            openPos = event.getPos().immutable();
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (!client.options.keyUse.isDown()) {
            handledPress = false;
        }
        if (openPos != null && (client.player == null || client.level != openLevel
                || client.player.distanceToSqr(Vec3.atCenterOf(openPos)) > CLOSE_DISTANCE_SQUARED
                || !openLevel.hasChunkAt(openPos)
                || !(openLevel.getBlockState(openPos).getBlock() instanceof EchoRockBlock))) {
            close();
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || openPos == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.level != openLevel) {
            return;
        }
        BlockState state = openLevel.getBlockState(openPos);
        if (!(state.getBlock() instanceof EchoRockBlock)) {
            return;
        }

        String key = COMMENT_KEY + state.getValue(EchoRockBlock.REPLY);
        Font font = client.font;
        FormattedCharSequence title = Component.translatable(key + ".title").getVisualOrderText();
        List<FormattedCharSequence> body = font.split(Component.translatable(key + ".body"), TEXT_WIDTH);
        Vec3 anchor = Vec3.atBottomCenterOf(openPos).add(0, 0.65, 0).subtract(event.getCamera().getPosition());
        PoseStack pose = event.getPoseStack();
        if (pose == null) {
            return;
        }
        pose.pushPose();
        pose.translate(anchor.x, anchor.y, anchor.z);
        pose.mulPose(event.getCamera().rotation());
        pose.scale(0.0125F, -0.0125F, 0.0125F);

        MultiBufferSource.BufferSource buffer = client.renderBuffers().bufferSource();
        int y = -font.lineHeight * (body.size() + 1) - 4;
        int halfWidth = Math.max(TEXT_WIDTH, font.width(title)) / 2 + 6;
        VertexConsumer background = buffer.getBuffer(RenderType.textBackground());
        background.addVertex(pose.last().pose(), -halfWidth, y - 5, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        background.addVertex(pose.last().pose(), -halfWidth, 4, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        background.addVertex(pose.last().pose(), halfWidth, 4, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        background.addVertex(pose.last().pose(), halfWidth, y - 5, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        buffer.endBatch(RenderType.textBackground());
        pose.translate(0, 0, 0.01F);
        drawLine(font, title, y, 0xFF8DE6DA, pose, buffer);
        y += font.lineHeight + 4;
        for (FormattedCharSequence line : body) {
            drawLine(font, line, y, 0xFFFFFFFF, pose, buffer);
            y += font.lineHeight;
        }
        buffer.endBatch();
        pose.popPose();
    }

    private static void drawLine(Font font, FormattedCharSequence text, int y, int color,
            PoseStack pose, MultiBufferSource buffer) {
        font.drawInBatch(text, -font.width(text) / 2.0F, y, color, false, pose.last().pose(),
                buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
    }

    private static void close() {
        openLevel = null;
        openPos = null;
    }
}
