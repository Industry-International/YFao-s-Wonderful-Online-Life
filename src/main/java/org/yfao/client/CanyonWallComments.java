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
import org.yfao.block.EchoRockBlock;
import org.yfao.wol;
import org.yfao.worldgen.ModBiomes;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class CanyonWallComments {
    private static final int RANGE = 48;
    private static final int SPACING = 32;
    private static final int SUMMARY_RANGE = 32;
    private static final int FLOOR_RANGE = 9;
    private static final int WALL_COMMENT_COUNT = 30;
    private static final String COMMENT_KEY = "comment.yfaos_wonderful_online_life.canyon_wall.";
    private static final String DECK_KEY = "comment.yfaos_wonderful_online_life.canyon_deck.";
    // 坐标相对于中层回声岩，横向正值朝岩壁内侧。按顺序对应组内短评。
    private static final List<Topic> TOPICS = List.of(
            new Topic("entry", 17, List.of(new Slot(0, 16, 0), new Slot(1, 18, 0))),
            new Topic("ridge", 0, List.of(new Slot(-1, 0, 0), new Slot(1, -2, 0), new Slot(2, 2, 0))),
            new Topic("ramp", -14, List.of(new Slot(-3, -11, 0), new Slot(1, -11, 0), new Slot(-2, -9, 0))));

    private static ClientLevel sampledLevel;
    private static List<Comment> comments = List.of();
    private static List<Deck> decks = List.of();

    private CanyonWallComments() {}

    @SubscribeEvent
    public static void update(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || client.player == null) {
            sampledLevel = null;
            comments = List.of();
            decks = List.of();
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
            if (row == 1) {
                continue;
            }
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
                            visible.add(new Comment(new Vec3(edge, y + 0.65, z + 0.5),
                                    facing, COMMENT_KEY + wallCommentIndex(x, y, z, row, facing)));
                        }
                    }
                }
            }
        }
        comments = visible;
        decks = findDecks(level, player, floor + 11, sample);
    }

    private static int wallCommentIndex(int x, int y, int z, int row, int facing) {
        int hash = x * 0x45D9F3B ^ y * 0x27D4EB2D ^ z * 0x165667B1 ^ row * 0x9E3779B9 ^ facing;
        hash ^= hash >>> 16;
        hash *= 0x7FEB352D;
        hash ^= hash >>> 15;
        return Math.floorMod(hash, WALL_COMMENT_COUNT);
    }

    private static List<Deck> findDecks(ClientLevel level, BlockPos player, int y, BlockPos.MutableBlockPos sample) {
        List<Deck> nearby = new ArrayList<>();
        int radius = SUMMARY_RANGE + 5;
        for (int z = player.getZ() - radius; z <= player.getZ() + radius; z++) {
            for (int x = player.getX() - radius; x <= player.getX() + radius; x++) {
                if (!level.hasChunkAt(sample.set(x, y, z))) {
                    continue;
                }
                var state = level.getBlockState(sample);
                if (!(state.getBlock() instanceof EchoRockBlock) || state.getValue(EchoRockBlock.REPLY) != 1
                        || !level.getBiome(sample).is(ModBiomes.COMMENT_CANYON)) {
                    continue;
                }
                int inward = state.getValue(EchoRockBlock.FACING).getStepX();
                if (inward != 0) {
                    nearby.add(sampleDeck(level, new BlockPos(x, y, z), inward, sample));
                }
            }
        }
        return nearby;
    }

    private static Deck sampleDeck(ClientLevel level, BlockPos rock, int inward, BlockPos.MutableBlockPos sample) {
        List<CommentGroup> groups = new ArrayList<>();
        for (Topic topic : TOPICS) {
            List<Comment> lines = new ArrayList<>();
            for (int index = 0; index < topic.slots().size(); index++) {
                Slot slot = topic.slots().get(index);
                int x = rock.getX() + slot.inward() * inward;
                int y = rock.getY() + slot.height();
                int z = rock.getZ() + slot.along();
                if (level.hasChunkAt(sample.set(x, y, z)) && level.getBlockState(sample).isAir()
                        && level.getBlockState(sample.setY(y + 1)).isAir()
                        && isSolid(level, sample, x, y - 1, z)
                        && isSolid(level, sample, x + inward, y - 1, z)) {
                    lines.add(new Comment(new Vec3(x + 0.5, y + 0.46 + index * 0.13, z + 0.5),
                            DECK_KEY + topic.key() + "." + index));
                }
            }
            if (lines.size() >= 2) {
                groups.add(new CommentGroup(Vec3.atBottomCenterOf(rock.offset(0, 0, topic.along())), lines));
            }
        }
        Vec3 summary = null;
        for (int distance = 7; distance >= 0; distance--) {
            int x = rock.getX() - distance * inward;
            int y = rock.getY() + 1;
            int z = rock.getZ();
            if (level.hasChunkAt(sample.set(x, y, z)) && isSolid(level, sample, x, y, z)
                    && hasClearView(level, sample, x, y, z, -inward)) {
                summary = new Vec3(x + 0.5 - 2.25 * inward, y + 0.75, z + 0.5);
                break;
            }
        }
        return new Deck(inward, summary, groups);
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
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        PoseStack pose = event.getPoseStack();
        if (pose == null || client.player == null || client.level != sampledLevel) {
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
            draw(event, pose, font, buffer, offset, 0.068F, 0, comment.key(), 0xFFFFF1D5);
        }
        CommentGroup nearest = null;
        double nearestDistance = FLOOR_RANGE * FLOOR_RANGE;
        for (Deck deck : decks) {
            if (deck.summary() != null && !deck.groups().isEmpty()
                    && !EchoRockComments.isOpenNear(client.level, deck.summary(), FLOOR_RANGE)) {
                Vec3 offset = deck.summary().subtract(camera);
                if (offset.x * deck.inward() > 0 && offset.lengthSqr() <= SUMMARY_RANGE * SUMMARY_RANGE) {
                    draw(event, pose, font, buffer, offset, 0.052F, -10, DECK_KEY + "summary.title", 0xFFFFDA93);
                    draw(event, pose, font, buffer, offset, 0.044F, 2, DECK_KEY + "summary.body", 0xFFFFF1D5);
                }
            }
            for (CommentGroup group : deck.groups()) {
                double distance = client.player.distanceToSqr(group.center());
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = group;
                }
            }
        }
        // 先选最近的一组再避让，避免另一组短评顶替；关闭回复后下一帧即可恢复。
        if (nearest != null && !EchoRockComments.isOpenNear(client.level, nearest.center(), FLOOR_RANGE)) {
            for (Comment line : nearest.lines()) {
                Vec3 offset = line.position().subtract(camera);
                float scale = Math.min(0.023F, (float) offset.length() * 0.007F);
                draw(event, pose, font, buffer, offset, scale, -5, line.key(), 0xFFFFF1D5);
            }
        }
        buffer.endBatch();
    }

    private static void draw(RenderLevelStageEvent event, PoseStack pose, Font font,
            MultiBufferSource buffer, Vec3 offset, float scale, int y, String key, int color) {
        Component title = Component.translatable(key);
        pose.pushPose();
        pose.translate(offset.x, offset.y, offset.z);
        pose.mulPose(event.getCamera().rotation());
        pose.scale(scale, -scale, scale);
        font.drawInBatch(title, -font.width(title) / 2.0F, y, color,
                true, pose.last().pose(), buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    private record Comment(Vec3 position, int facing, String key) {
        private Comment(Vec3 position, String key) {
            this(position, 0, key);
        }
    }
    private record Slot(int inward, int along, int height) {}
    private record Topic(String key, int along, List<Slot> slots) {}
    private record CommentGroup(Vec3 center, List<Comment> lines) {}
    private record Deck(int inward, Vec3 summary, List<CommentGroup> groups) {}
}
