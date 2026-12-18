package org.yfao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.yfao.block.CocoonFeed;
import org.yfao.network.WheatAd;
import org.yfao.wol;
import org.yfao.worldgen.CocoonWorldgen;

/** 纸片随麦穗留在世界里，走近时缩小，经过后自然离开视野。 */
@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class WheatAdRenderer {
    private static final String KEY = "cocoon." + wol.MODID + ".ad.";
    private static final RenderType PAPER = RenderType.text(ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "textures/entity/wheat_ad.png"));

    private WheatAdRenderer() {}

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = event.getPoseStack();
        if (mc.level == null || mc.player == null || pose == null || mc.player.isSpectator()) {
            return;
        }
        WheatAd ad = CocoonFeed.paper(mc.player);
        if (ad.story() == WheatAd.Story.HIDDEN || !mc.level.hasChunkAt(ad.stalk())
                || !CocoonWorldgen.isWheatTip(mc.level.getBlockState(ad.stalk()))) {
            return;
        }
        // 把纸片夹在穗尖向读者的一侧，抬高下沿，避免前排麦秆遮住标题。
        Vec3 offset = WheatAd.center(ad.stalk()).subtract(event.getCamera().getPosition());
        offset = offset.subtract(offset.multiply(1, 0, 1).normalize().scale(0.55));
        double distance = offset.length();
        if (distance < 1 || distance > 10) {
            return;
        }
        var buffers = mc.renderBuffers().bufferSource();
        float scale = Math.min(0.018F, (float) distance * 0.0036F);
        pose.pushPose();
        pose.translate(offset.x, offset.y, offset.z);
        pose.mulPose(event.getCamera().rotation());
        pose.scale(scale, -scale, scale);
        var matrix = pose.last().pose();
        var paper = buffers.getBuffer(PAPER);
        int light = LightTexture.FULL_BRIGHT;
        paper.addVertex(matrix, -80, -28, 0).setColor(-1).setUv(0, 0).setLight(light);
        paper.addVertex(matrix, -80, 28, 0).setColor(-1).setUv(0, 1).setLight(light);
        paper.addVertex(matrix, 80, 28, 0).setColor(-1).setUv(1, 1).setLight(light);
        paper.addVertex(matrix, 80, -28, 0).setColor(-1).setUv(1, 0).setLight(light);
        buffers.endBatch(PAPER);
        pose.translate(0, 0, 0.4);
        String story = KEY + ad.story().name().toLowerCase(Locale.ROOT);
        line(mc.font, pose, buffers, story + ".title", -70, -16, 140, 0xff592e14);
        line(mc.font, pose, buffers, story + ".body", -70, -3, 140, 0xff392819);
        line(mc.font, pose, buffers, KEY + (ad.replay() ? "replay" : "sponsor"), -70, 11, 78, 0xff815d39);
        line(mc.font, pose, buffers, KEY + "skip", 21, 11, 49, 0xff344e26);
        buffers.endBatch();
        pose.popPose();
    }

    private static void line(Font font, PoseStack pose, MultiBufferSource buffers, String key,
                             int x, int y, int width, int color) {
        Component text = Component.translatable(key);
        float scale = Math.min(1, width / (float) Math.max(1, font.width(text)));
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, scale);
        font.drawInBatch(text, 0, 0, color, false, pose.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
