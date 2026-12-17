package org.yfao.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.yfao.wol;
import org.yfao.worldgen.ModBiomes;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class CanyonWallComments {
    private static final int RANGE = 48;
    private static final int SPACING = 32;
    private static final String COMMENT_KEY = "comment.yfaos_wonderful_online_life.canyon_wall.";

    private static ClientLevel sampledLevel;
    private static List<Comment> comments = List.of();

    private CanyonWallComments() {}

    @SubscribeEvent
    public static void update(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || client.player == null) {
            sampledLevel = null;
            comments = List.of();
            return;
        }
        if (sampledLevel == level && client.player.tickCount % 20 != 0) {
            return;
        }
        sampledLevel = level;
        BlockPos player = client.player.blockPosition();
        int floor = level.getSeaLevel() + 5;
        List<Comment> visible = new ArrayList<>();
        BlockPos.MutableBlockPos sample = new BlockPos.MutableBlockPos();
        for (int row = 0; row < 3; row++) {
            int y = floor + 4 + row * 6;
            int offset = row * 9;
            int firstZ = Math.floorDiv(player.getZ() - RANGE - offset, SPACING) * SPACING + offset;
            for (int z = firstZ; z <= player.getZ() + RANGE; z += SPACING) {
                for (int x = player.getX() - RANGE; x <= player.getX() + RANGE; x++) {
                    if (!level.hasChunkAt(sample.set(x, y, z))
                            || !level.getBiome(sample).is(ModBiomes.COMMENT_CANYON)
                            || !isSolid(level, sample, x, y, z)
                            || !isSolid(level, sample, x, y - 1, z)) {
                        continue;
                    }
                    for (int facing = -1; facing <= 1; facing += 2) {
                        if (hasClearView(level, sample, x, y, z, facing)) {
                            double edge = facing > 0 ? x + 3.25 : x - 2.25;
                            visible.add(new Comment(new Vec3(edge, y + 0.65, z + 0.5), facing,
                                    row * 2 + (facing > 0 ? 1 : 0)));
                        }
                    }
                }
            }
        }
        comments = visible;
    }

    private static boolean isSolid(ClientLevel level, BlockPos.MutableBlockPos sample, int x, int y, int z) {
        return level.getBlockState(sample.set(x, y, z)).isSolidRender(level, sample);
    }

    private static boolean hasClearView(ClientLevel level, BlockPos.MutableBlockPos sample,
            int x, int y, int z, int facing) {
        for (int distance = 1; distance <= 8; distance++) {
            int front = x + distance * facing;
            if (!level.hasChunkAt(sample.set(front, y, z))
                    || !level.getBlockState(sample).isAir()
                    || !level.getBlockState(sample.setY(y + 1)).isAir()) {
                return false;
            }
        }
        return true;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || comments.isEmpty()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        PoseStack pose = event.getPoseStack();
        if (pose == null || client.level != sampledLevel) {
            return;
        }
        Font font = client.font;
        MultiBufferSource.BufferSource buffer = client.renderBuffers().bufferSource();
        Vec3 camera = event.getCamera().getPosition();
        for (Comment comment : comments) {
            Vec3 offset = comment.position().subtract(camera);
            if (offset.lengthSqr() > RANGE * RANGE || offset.x * comment.facing() >= 0) {
                continue;
            }
            Component title = Component.translatable(COMMENT_KEY + comment.line());
            pose.pushPose();
            pose.translate(offset.x, offset.y, offset.z);
            pose.mulPose(event.getCamera().rotation());
            pose.scale(0.068F, -0.068F, 0.068F);
            font.drawInBatch(title, -font.width(title) / 2.0F, -font.lineHeight / 2.0F, 0xFFFFF1D5,
                    true, pose.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffer.endBatch();
    }

    private record Comment(Vec3 position, int facing, int line) {}
}
