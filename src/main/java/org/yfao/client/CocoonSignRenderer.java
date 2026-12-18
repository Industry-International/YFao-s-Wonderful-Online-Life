package org.yfao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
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
import org.yfao.block.CocoonFeed;
import org.yfao.block.CocoonSignBlock;
import org.yfao.block.CocoonSignEntity;
import org.yfao.network.CocoonView;
import org.yfao.network.CocoonView.Headline;
import org.yfao.registry.CocoonSigns;
import org.yfao.wol;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class CocoonSignRenderer implements BlockEntityRenderer<CocoonSignEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "textures/entity/cocoon_sign.png");
    private static final float[] TIMES = {0, 0.13F, 0.74F, 0.88F, 1};
    private static final float[] ANGLES = {0, -3, 94, 89, 90};
    private static final String KEY = "cocoon." + wol.MODID + ".";
    private static final ResourceLocation WHEAT = ResourceLocation.fromNamespaceAndPath(
            wol.MODID, "textures/entity/cocoon_vote.png");
    private final ModelPart wheat;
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
        MeshDefinition stalk = new MeshDefinition();
        stalk.getRoot().addOrReplaceChild("ear", CubeListBuilder.create().texOffs(0, 0)
                .addBox(-3.5F, -15, -0.1F, 7, 15, 0), PartPose.ZERO);
        wheat = LayerDefinition.create(stalk, 16, 16).bakeRoot().getChild("ear");
    }

    @Override
    public AABB getRenderBoundingBox(CocoonSignEntity sign) {
        return new AABB(sign.getBlockPos()).expandTowards(0, -1, 0).inflate(0.35, 0, 0.35);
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
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-heading - offset));
        pose.pushPose();
        pose.scale(1, -1, -1);
        board.render(pose, buffers.getBuffer(RenderType.entityCutout(TEXTURE)), light, overlay);
        pose.popPose();

        var player = Minecraft.getInstance().player;
        CocoonFeed.Page page = player == null ? null : CocoonFeed.page(player);
        CocoonView view = page == null ? CocoonView.CLEAR : page.view();
        boolean personal = view.headline() != Headline.ADS && sign.getBlockPos().equals(view.board());
        boolean refresh = personal && time < view.refreshUntil();
        Component label = personal ? headline(page, refresh)
                : Component.translatable("block." + wol.MODID + ".cocoon_sign.line" + sign.labelIndex());
        float age = time - view.arrived() + partialTick;
        // 先回应上一段路上的行为，投票前还原该站原题；手放牌不参与。
        if (personal && !refresh && age < 45) {
            int line = CocoonFeed.pulse(player).sign();
            if (line >= 0) {
                label = Component.translatable(KEY + "link.sign." + line);
            }
        }
        Component poll = null;
        if (personal && view.voting() && !refresh && age >= 60) {
            poll = Component.translatable(KEY + (age < 100 ? "support" : "voters"));
        }
        for (int face = 0; face < 2; face++) {
            drawLabel(pose, buffers, light, label, poll == null ? 0 : 0.086F);
            if (poll != null) {
                drawLabel(pose, buffers, light, poll, -0.086F);
            }
            pose.mulPose(Axis.YP.rotationDegrees(180));
        }
        pose.popPose();
        if (personal && view.voting()) {
            // 面向读者，避开木棍和转动的牌面，背面读者也能看到独自留下的那一株。
            pose.mulPose(Axis.YP.rotationDegrees(180 - Minecraft.getInstance().gameRenderer.getMainCamera().getYRot()));
            drawWheat(pose, buffers, light, overlay, view.headline() == Headline.LOVE, age);
        }
        pose.popPose();
    }

    private Component headline(CocoonFeed.Page page, boolean refresh) {
        if (refresh) {
            return Component.translatable(KEY + "refresh");
        }
        String prefix = KEY + page.topic();
        return switch (page.view().headline()) {
            case BENEFITS -> Component.translatable(prefix + "benefits");
            case RISKS -> Component.translatable(prefix + "risks");
            case LOVE -> Component.translatable(prefix + "love");
            case HATE -> Component.translatable(prefix + "hate");
            default -> Component.translatable("block." + wol.MODID + ".cocoon_sign.line0");
        };
    }

    // 用三株像素麦穗表决。左右两株在公布人数时缩回，中央那株继续独自表态。
    private void drawWheat(PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                           boolean nod, float age) {
        var vertices = buffers.getBuffer(RenderType.entityCutout(WHEAT));
        for (int i = -1; i <= 1; i++) {
            float scale = i == 0 ? 1 : Mth.clamp((110 - age) / 10, 0, 1);
            if (scale == 0) {
                continue;
            }
            float beat = Mth.sin((age + 2 * i) * Mth.TWO_PI / 22);
            pose.pushPose();
            pose.translate(0.42 * i, -1.625, 0.14);
            pose.scale(0.82F, -scale * 1.36F, -0.82F);
            if (nod) {
                pose.mulPose(Axis.XP.rotationDegrees(12 + 12 * beat));
            } else {
                pose.mulPose(Axis.ZP.rotationDegrees(12 * beat));
            }
            wheat.render(pose, vertices, light, overlay);
            pose.popPose();
        }
    }

    private void drawLabel(PoseStack pose, MultiBufferSource buffers, int light, Component label, float y) {
        int width = font.width(label);
        float scale = Math.min(y == 0 ? 0.026F : 0.018F, 1.02F / Math.max(width, 1));
        pose.pushPose();
        pose.translate(0, y, 0.033);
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
