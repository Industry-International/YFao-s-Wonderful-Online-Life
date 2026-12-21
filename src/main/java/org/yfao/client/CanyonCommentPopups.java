package org.yfao.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.yfao.worldgen.ModBiomes;
import org.yfao.wol;

@EventBusSubscriber(modid = wol.MODID, value = Dist.CLIENT)
public final class CanyonCommentPopups {
    private static final String COMMENT_KEY = "comment.yfaos_wonderful_online_life.canyon_popup.";
    private static final int COMMENT_COUNT = 30;
    private static final long DISPLAY_MILLIS = 5_000;
    private static final long MIN_INTERVAL_MILLIS = 30_000;
    private static final long MAX_INTERVAL_MILLIS = 60_000;
    private static final long FADE_MILLIS = 700;
    private static final int CARD_MAX_WIDTH = 280;
    private static final int CROSSHAIR_CLEARANCE = 18;
    private static final int BOTTOM_CLEARANCE = 64;
    private static final int VERTICAL_PADDING = 4;
    private static final int AUTHOR_GAP = 3;
    private static final Random RANDOM = new Random();
    private static final List<Integer> remainingComments = new ArrayList<>(COMMENT_COUNT);

    private static ClientLevel trackedLevel;
    private static boolean wasInCanyon;
    private static int activeComment = -1;
    private static int lastComment = -1;
    private static long visibleUntil;
    private static long nextCommentAt;
    private static long lastCommentAt;

    private CanyonCommentPopups() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (level == null || client.player == null) {
            resetSession();
            return;
        }
        if (trackedLevel != level) {
            trackedLevel = level;
            wasInCanyon = false;
            activeComment = -1;
            visibleUntil = 0;
            nextCommentAt = 0;
        }

        boolean inCanyon = level.getBiome(client.player.blockPosition()).is(ModBiomes.COMMENT_CANYON);
        if (!inCanyon) {
            wasInCanyon = false;
            activeComment = -1;
            visibleUntil = 0;
            nextCommentAt = 0;
            return;
        }

        long now = Util.getMillis();
        if (!wasInCanyon) {
            wasInCanyon = true;
            if (lastCommentAt == 0 || now - lastCommentAt >= MIN_INTERVAL_MILLIS) {
                showNextComment(now);
            } else {
                nextCommentAt = lastCommentAt + MIN_INTERVAL_MILLIS;
            }
        } else if (nextCommentAt != 0 && now >= nextCommentAt) {
            showNextComment(now);
        }
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        Minecraft client = Minecraft.getInstance();
        if (activeComment < 0 || client.player == null || client.level != trackedLevel
                || client.options.hideGui || client.screen != null) {
            return;
        }

        long remainingMillis = visibleUntil - Util.getMillis();
        if (remainingMillis <= 0) {
            return;
        }
        int alpha = remainingMillis < FADE_MILLIS
                ? (int) (255 * remainingMillis / FADE_MILLIS)
                : 255;
        var gui = event.getGuiGraphics();
        Font font = client.font;
        int maxTextWidth = Math.max(80, Math.min(CARD_MAX_WIDTH - 24, gui.guiWidth() - 40));
        Component author = Component.translatable(COMMENT_KEY + activeComment + ".name");
        Component body = Component.translatable(COMMENT_KEY + activeComment + ".body");
        List<FormattedCharSequence> lines = font.split(body, maxTextWidth);
        int textWidth = font.width(author);
        for (FormattedCharSequence line : lines) {
            textWidth = Math.max(textWidth, font.width(line));
        }

        int cardWidth = Math.min(gui.guiWidth() - 16, textWidth + 28);
        int cardHeight = 2 * VERTICAL_PADDING + AUTHOR_GAP + (1 + lines.size()) * font.lineHeight;
        int bottom = gui.guiHeight() - BOTTOM_CLEARANCE;
        int availableHeight = bottom - (gui.guiHeight() / 2 + CROSSHAIR_CLEARANCE);
        if (availableHeight <= 0) {
            return;
        }

        // 以 GUI 坐标为准。仅当小窗口或额外换行挤占准星和状态栏之间的空间时等比缩小。
        float scale = Math.min(1.0F, (float) availableHeight / cardHeight);
        int left = (gui.guiWidth() - Math.round(cardWidth * scale)) / 2;
        int top = bottom - Math.round(cardHeight * scale);
        gui.pose().pushPose();
        gui.pose().translate(left, top, 0);
        gui.pose().scale(scale, scale, 1.0F);
        gui.fill(0, 0, cardWidth, cardHeight, withAlpha(0x151D24, alpha * 216 / 255));
        gui.fill(0, 0, 2, cardHeight, withAlpha(0x8DE6DA, alpha));
        gui.drawString(font, author, 12, VERTICAL_PADDING, withAlpha(0x8DE6DA, alpha), false);
        int y = VERTICAL_PADDING + font.lineHeight + AUTHOR_GAP;
        for (FormattedCharSequence line : lines) {
            gui.drawString(font, line, 12, y, withAlpha(0xFFF7EA, alpha), false);
            y += font.lineHeight;
        }
        gui.pose().popPose();
    }

    private static void showNextComment(long now) {
        if (remainingComments.isEmpty()) {
            for (int index = 0; index < COMMENT_COUNT; index++) {
                remainingComments.add(index);
            }
            Collections.shuffle(remainingComments, RANDOM);
            if (remainingComments.size() > 1 && remainingComments.get(0) == lastComment) {
                Collections.swap(remainingComments, 0, 1);
            }
        }
        activeComment = remainingComments.remove(0);
        lastComment = activeComment;
        visibleUntil = now + DISPLAY_MILLIS;
        lastCommentAt = now;
        nextCommentAt = now + MIN_INTERVAL_MILLIS
                + RANDOM.nextLong(MAX_INTERVAL_MILLIS - MIN_INTERVAL_MILLIS + 1);
    }

    private static int withAlpha(int rgb, int alpha) {
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    private static void resetSession() {
        trackedLevel = null;
        wasInCanyon = false;
        activeComment = -1;
        lastComment = -1;
        visibleUntil = 0;
        nextCommentAt = 0;
        lastCommentAt = 0;
        remainingComments.clear();
    }
}
