package org.yfao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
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
    private static final long THROW_COMMENT_MILLIS = 6_000;
    private static final int TEXT_WIDTH = 124;
    private static final String COMMENT_KEY = "comment.yfaos_wonderful_online_life.echo_rock.";
    private static final int THREAD_COUNT = 10;

    private static ClientLevel openLevel;
    private static BlockPos openPos;
    private static long throwCommentDeadline;
    private static boolean handledPress;

    private EchoRockComments() {}

    /** 只查询当前世界的回复位置，右键与投掷打开的卡片共用同一避让规则。 */
    static boolean isOpenNear(ClientLevel level, Vec3 position, double radius) {
        return openLevel == level && openPos != null && openPos.closerToCenterThan(position, radius);
    }

    /** 投掷可以探测到八格以外的岩台，回复按时关闭。 */
    public static void openFromThrow(BlockPos pos) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null && client.player != null && client.level.hasChunkAt(pos)
                && client.level.getBlockState(pos).getBlock() instanceof EchoRockBlock) {
            open(client.level, pos);
            throwCommentDeadline = Util.getMillis() + THROW_COMMENT_MILLIS;
        }
    }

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
            open(client.level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (!client.options.keyUse.isDown()) {
            handledPress = false;
        }
        if (openPos != null && (client.player == null || client.level != openLevel
                || !openLevel.hasChunkAt(openPos)
                || !(openLevel.getBlockState(openPos).getBlock() instanceof EchoRockBlock))) {
            close();
        } else if (openPos != null) {
            if (throwCommentDeadline != 0 ? Util.getMillis() >= throwCommentDeadline
                    : client.player.distanceToSqr(Vec3.atCenterOf(openPos)) > CLOSE_DISTANCE_SQUARED) {
                close();
            }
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

        String key = COMMENT_KEY + threadIndex(openPos, state) + "." + state.getValue(EchoRockBlock.REPLY);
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
        boolean fromThrow = throwCommentDeadline != 0;
        float scale = 0.0125F;
        if (fromThrow) {
            scale *= Mth.clamp((float) anchor.length() / 4.0F, 1.0F, 3.0F);
        }
        pose.scale(scale, -scale, scale);

        MultiBufferSource.BufferSource buffer = client.renderBuffers().bufferSource();
        int y = -font.lineHeight * (body.size() + 1) - 4;
        int halfWidth = Math.max(TEXT_WIDTH, font.width(title)) / 2 + 6;
        RenderType backgroundType = fromThrow ? RenderType.textBackgroundSeeThrough() : RenderType.textBackground();
        Font.DisplayMode displayMode = fromThrow ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL;
        VertexConsumer background = buffer.getBuffer(backgroundType);
        background.addVertex(pose.last().pose(), -halfWidth, y - 5, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        background.addVertex(pose.last().pose(), -halfWidth, 4, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        background.addVertex(pose.last().pose(), halfWidth, 4, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        background.addVertex(pose.last().pose(), halfWidth, y - 5, 0).setColor(0xE0202329).setLight(LightTexture.FULL_BRIGHT);
        buffer.endBatch(backgroundType);
        pose.translate(0, 0, 0.01F);
        drawLine(font, title, y, 0xFF8DE6DA, pose, buffer, displayMode);
        y += font.lineHeight + 4;
        for (FormattedCharSequence line : body) {
            drawLine(font, line, y, 0xFFFFFFFF, pose, buffer, displayMode);
            y += font.lineHeight;
        }
        buffer.endBatch();
        pose.popPose();
    }

    private static void drawLine(Font font, FormattedCharSequence text, int y, int color,
            PoseStack pose, MultiBufferSource buffer, Font.DisplayMode displayMode) {
        font.drawInBatch(text, -font.width(text) / 2.0F, y, color, false, pose.last().pose(),
                buffer, displayMode, 0, LightTexture.FULL_BRIGHT);
    }

    private static int threadIndex(BlockPos pos, BlockState state) {
        int facing = state.getValue(EchoRockBlock.FACING).getStepX();
        BlockPos root = switch (state.getValue(EchoRockBlock.REPLY)) {
            case 1 -> pos.offset(facing, 5, -6);
            case 2 -> pos.offset(facing * 3, 10, 4);
            default -> pos;
        };
        return Math.floorMod(root.hashCode(), THREAD_COUNT);
    }

    private static void close() {
        openLevel = null;
        openPos = null;
        throwCommentDeadline = 0;
    }

    private static void open(ClientLevel level, BlockPos pos) {
        openLevel = level;
        openPos = pos.immutable();
        throwCommentDeadline = 0;
    }
}
