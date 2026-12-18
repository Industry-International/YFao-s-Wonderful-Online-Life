package org.yfao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.yfao.block.StrawFriendBlock;
import org.yfao.block.StrawFriendEntity;
import org.yfao.registry.CocoonSigns;
import org.yfao.wol;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class StrawFriendRenderer implements BlockEntityRenderer<StrawFriendEntity> {
    private static final RenderType CLOTH = RenderType.entityCutout(
            ResourceLocation.fromNamespaceAndPath(wol.MODID, "textures/entity/straw_friend.png"));
    private static final String KEY = "block." + wol.MODID + ".straw_friend.";
    private final ModelPart stake = bake(CubeListBuilder.create().texOffs(48, 0).addBox(-1.5F, -23, -1.5F, 3, 23, 3));
    private final ModelPart coat = bake(CubeListBuilder.create()
            .texOffs(61, 0).addBox(-5, -3, -3.5F, 10, 13, 7)
            .texOffs(0, 27).addBox(-6, 9, -4, 12, 5, 8)
            .texOffs(41, 27).addBox(-5.5F, -4, -4, 11, 3, 8)
            .texOffs(0, 52).addBox(1, -2, -4.5F, 3, 6, 1));
    private final ModelPart pumpkin = bake(CubeListBuilder.create()
            .texOffs(0, 0).addBox(-6, -11, -5.5F, 12, 11, 11)
            .texOffs(22, 42).addBox(-1, -14, -1, 2, 3, 2));
    private final ModelPart sweat = bake(CubeListBuilder.create().texOffs(98, 2).addBox(-4.5F, -6, 0, 9, 12, 0));
    private final ModelPart left = sleeve(true);
    private final ModelPart right = sleeve(false);
    private final ModelPart plaque = bake(CubeListBuilder.create().texOffs(33, 42).addBox(-9, -4, -0.5F, 18, 8, 1));
    private final Font font;
    private final ItemRenderer items;

    private StrawFriendRenderer(BlockEntityRendererProvider.Context context) {
        font = context.getFont();
        items = context.getItemRenderer();
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(CocoonSigns.FRIEND_ANCHOR.get(), StrawFriendRenderer::new);
    }

    private static ModelPart bake(CubeListBuilder cubes) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("part", cubes, PartPose.ZERO);
        return LayerDefinition.create(mesh, 128, 64).bakeRoot().getChild("part");
    }

    private static ModelPart sleeve(boolean torn) {
        CubeListBuilder arm = CubeListBuilder.create().texOffs(81, torn ? 27 : 39)
                .addBox(-1, -2.5F, -2.5F, 11, 5, 5)
                .texOffs(0, 42).addBox(9, -1.5F, -1.5F, 4, 3, 3);
        if (torn) {
            for (int i = 0; i < 3; i++) {
                arm.texOffs(16, 42).addBox(3 + i * 1.4F, -1 + (i % 2), -2.8F, 1, 4, 1);
            }
        }
        return bake(arm);
    }

    @Override
    public AABB getRenderBoundingBox(StrawFriendEntity friend) {
        return new AABB(friend.getBlockPos()).expandTowards(0, 2.2, 0).inflate(1.05, 0, 1.05);
    }

    static float ease(float progress) {
        float t = Mth.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static float pulse(float age, int start, int length) {
        float t = (age - start) / length;
        return ease(t / 0.42F) * (1 - ease((t - 0.42F) / 0.58F));
    }

    @Override
    public void render(StrawFriendEntity friend, float partial, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        var visit = StrawAudience.at(friend.getBlockPos());
        float time = (friend.getLevel().getGameTime() % 120) + partial;
        float breeze = Mth.sin(time * Mth.TWO_PI / 120);
        float duck = visit == null ? 0 : visit.beat(false, partial);
        float jump = visit == null ? 0 : visit.beat(true, partial);
        // 道具在袖口消失后才松肩。手臂回到原位时，道具不会反向钻出来。
        float tuckTime = visit == null ? 0 : visit.tuck + partial;
        float hideTime = visit == null ? 0 : visit.hide + partial;
        float folded = ease((tuckTime - 1) / 15);
        float tuck = folded * (1 - ease((tuckTime - 18) / 14));
        float hide = ease((hideTime - 1) / 19) * (1 - ease((hideTime - 21) / 17));
        float lift = visit == null ? 0 : visit.lift(partial) * (1 - folded) * (1 - ease((hideTime - 12) / 8));
        float reveal = visit == null ? 0 : ease(Mth.lerp(partial, visit.previousReveal, visit.reveal) / 16F);
        float turn = visit == null || visit.flip == 0 ? 0 : 180 * (ease((visit.flip + partial) / 15)
                - ease((visit.flip + partial - 38) / 17));
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-friend.getBlockState().getValue(StrawFriendBlock.FACING).toYRot()));
        draw(stake, pose, buffers, light, overlay);
        // 肩膀先沉，头晚两刻跟下去。跳时木桩不动，南瓜离开围巾再落下。
        pose.translate(0, (23 - 4.8F * duck - 1.2F * jump) / 16, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(0.8F * breeze + 4 * duck - 3 * tuck));
        draw(coat, pose, buffers, light, overlay);
        pose.pushPose();
        float late = visit == null ? 0 : visit.beat(false, partial - 2);
        float lean = visit == null ? 0 : ease(Mth.lerp(partial, visit.previousTilt, visit.tilt) / 45F);
        float flinch = visit == null ? 0 : visit.flinch(partial);
        pose.translate(0, (3.7F + 7 * jump + 1.2F * (duck - late)) / 16, 0);
        pose.mulPose(Axis.YP.rotationDegrees(turn - 19 * tuck));
        pose.mulPose(Axis.ZP.rotationDegrees(-10 - 7 * lean + 14 * jump + 8 * flinch + breeze));
        pose.mulPose(Axis.XP.rotationDegrees(7 * late + (visit == null ? 0 : 17 * visit.nod(partial))));
        draw(pumpkin, pose, buffers, light, overlay);
        if (visit != null) drawSweat(visit.sweatTime(partial), pose, buffers, light, overlay);
        pose.popPose();

        for (int side = -1; side <= 1; side += 2) {
            pose.pushPose();
            boolean holding = side == 1 || visit != null && visit.bothHands();
            float reach = holding ? lift : 0;
            float back = holding ? hide : 0;
            float sweep = 33 * reach - 148 * back + 105 * tuck * (holding ? 1 : 0);
            float raise = -9 + 27 * reach - 36 * back + 6 * duck + 1.3F * side * breeze;
            if (holding) raise -= 17 * tuck;
            if (side == -1) {
                sweep += 37 * reveal;
                raise += 34 * reveal;
            }
            pose.translate(side * 0.26, 0, 0);
            pose.mulPose(Axis.YP.rotationDegrees(-side * sweep));
            pose.mulPose(Axis.ZP.rotationDegrees(side * raise));
            pose.pushPose();
            if (side == -1) pose.mulPose(Axis.YP.rotationDegrees(180));
            draw(side == 1 ? left : right, pose, buffers, light, overlay);
            pose.popPose();
            if (side == 1 && visit != null && lift > 0) {
                pose.translate(0.78 * (1 - 0.72 * tuck), 0.06, 0);
                pose.mulPose(Axis.YP.rotationDegrees(sweep));
                float size = 0.64F * lift;
                pose.scale(size, size, size);
                items.renderStatic(visit.prop.getDefaultInstance(), ItemDisplayContext.FIXED, light, overlay,
                        pose, buffers, friend.getLevel(), 0);
            }
            pose.popPose();
        }
        if (reveal > 0) {
            // 从袖口翻起，举到麦穗前方。手托住下沿，绕到背后也能看见纪录。
            pose.pushPose();
            pose.translate(-1.03 + 0.13 * reveal, -0.13 + 0.75 * reveal, 0.08 + 0.43 * reveal);
            pose.scale(reveal, reveal, reveal);
            pose.mulPose(Axis.XP.rotationDegrees(90 * (reveal - 1)));
            draw(plaque, pose, buffers, light, overlay);
            for (int face = 0; face < 2; face++) {
                label(pose, buffers, light, Component.translatable(KEY + (face == 0 ? "time" : "best")), 0.068F);
                label(pose, buffers, light, Component.translatable(KEY + "seconds", face == 0 ? visit.shown : visit.best), -0.074F);
                pose.mulPose(Axis.YP.rotationDegrees(180));
            }
            pose.popPose();
        }
        pose.popPose();
    }

    // 和南瓜共用贴图与头部姿态，单滴从额角鼓起，滑到脸侧后消失。
    private void drawSweat(float time, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        float phase = time % 48;
        if (phase <= 0 || phase >= 42) return;
        float slide = ease((phase - 10) / 32);
        float size = 0.46F * ease(phase / 6) * (1 + 0.14F * pulse(phase, 3, 9))
                * (1 - ease((phase - 36) / 6));
        pose.pushPose();
        pose.translate((5.5F + 1.1F * slide) / 16, (10.3F - 4.5F * slide) / 16, 5.72F / 16);
        pose.mulPose(Axis.ZP.rotationDegrees(8 + 10 * slide));
        pose.scale(size, size, size);
        draw(sweat, pose, buffers, light, overlay);
        pose.popPose();
    }

    private static void draw(ModelPart model, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.scale(1, -1, -1);
        model.render(pose, buffers.getBuffer(CLOTH), light, overlay);
        pose.popPose();
    }

    private void label(PoseStack pose, MultiBufferSource buffers, int light, Component text, float height) {
        int width = font.width(text);
        float scale = Math.min(0.016F, 0.98F / Math.max(1, width));
        pose.pushPose();
        pose.translate(0, height, 0.033);
        pose.scale(scale, -scale, scale);
        font.drawInBatch(text, -width * 0.5F, -4, 0xff362313, false, pose.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }
}
