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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.yfao.block.CocoonSignBlock;
import org.yfao.block.CocoonSignEntity;
import org.yfao.registry.CocoonSigns;
import org.yfao.wol;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class CocoonSignRenderer implements BlockEntityRenderer<CocoonSignEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "textures/entity/cocoon_sign.png");
    private static final float[] TIMES = {0, 0.13F, 0.74F, 0.88F, 1};
    private static final float[] ANGLES = {0, -3, 94, 89, 90};
    private final ModelPart board;
    private final Font font;

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(CocoonSigns.BOARD.get(), CocoonSignRenderer::new);
    }

    private CocoonSignRenderer(BlockEntityRendererProvider.Context context) {
        font = context.getFont();
        // 每行厚度均为一个像素，削掉上下两角；每行 UV 占两行（切面、侧面）。
        MeshDefinition mesh = new MeshDefinition();
        CubeListBuilder strips = CubeListBuilder.create();
        for (int row = 0; row < 7; row++) {
            int width = 26 - Math.abs(row - 3);
            strips.texOffs(0, row * 2).addBox(-13, row - 3.5F, -0.5F, width, 1, 1);
        }
        mesh.getRoot().addOrReplaceChild("board", strips, PartPose.ZERO);
        board = LayerDefinition.create(mesh, 64, 16).bakeRoot().getChild("board");
    }

    @Override
    public AABB getRenderBoundingBox(CocoonSignEntity sign) {
        return new AABB(sign.getBlockPos()).inflate(0.35, 0, 0.35);
    }

    @Override
    public void render(CocoonSignEntity sign, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        if (sign.getBlockState().getValue(CocoonSignBlock.HALF) != DoubleBlockHalf.UPPER) {
            return;
        }
        long time = sign.getLevel().getGameTime();
        float elapsed = sign.elapsed(time, partialTick);
        float offset = elapsed < 0 ? 2 * Mth.sin(((time % 100) + partialTick) * Mth.TWO_PI / 100)
                : turnAngle(elapsed / CocoonSignEntity.TURN_TICKS);
        float heading = sign.getBlockState().getValue(CocoonSignBlock.FACING).toYRot() + 90;
        pose.pushPose();
        pose.translate(0.5, 10.0 / 16, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-heading - offset));
        pose.pushPose();
        pose.scale(1, -1, -1);
        board.render(pose, buffers.getBuffer(RenderType.entityCutout(TEXTURE)), light, overlay);
        pose.popPose();

        Component label = Component.translatable("block." + wol.MODID + ".cocoon_sign.line" + sign.labelIndex());
        drawLabel(pose, buffers, light, label);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        drawLabel(pose, buffers, light, label);
        pose.popPose();
    }

    private void drawLabel(PoseStack pose, MultiBufferSource buffers, int light, Component label) {
        int width = font.width(label);
        float scale = Math.min(0.026F, 1.02F / Math.max(width, 1));
        pose.pushPose();
        pose.translate(0, 0, 0.033);
        pose.scale(scale, -scale, scale);
        font.drawInBatch(label, -width * 0.5F, -4, 0xff332516, false, pose.last().pose(), buffers,
                Font.DisplayMode.POLYGON_OFFSET, 0, light);
        pose.popPose();
    }

    private static float turnAngle(float progress) {
        for (int i = 1; i < TIMES.length; i++) {
            if (progress <= TIMES[i]) {
                float t = (progress - TIMES[i - 1]) / (TIMES[i] - TIMES[i - 1]);
                return Mth.lerp(t * t * (3 - 2 * t), ANGLES[i - 1], ANGLES[i]);
            }
        }
        return 90;
    }
}
