package org.yfao.client.message;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.yfao.message.Ground;
import org.yfao.message.MessagePackets.Action;
import org.yfao.message.MessagePackets.Command;
import org.yfao.message.MessagePackets.Mode;
import org.yfao.message.MessagePackets.View;
import org.yfao.message.Phrases;

import static org.yfao.message.Phrases.label;

/** 非暂停式阅读和个人管理横幅。 */
final class MessageScreen extends Screen {
    private final Mode mode;
    private final List<View> views;
    private int index;
    private boolean confirm;
    private boolean locked;

    static MessageScreen read(List<View> nearby) {
        return new MessageScreen(Mode.UPSERT, nearby);
    }

    MessageScreen(Mode mode, List<View> views) {
        super(label(mode == Mode.MINE ? "mine" : "read"));
        this.mode = mode;
        this.views = views;
    }

    private View selected() {
        if (views.isEmpty()) {
            return null;
        }
        var view = views.get(index);
        return mode == Mode.UPSERT ? MessageClient.current(view.id()) : view;
    }

    private void button(int offset, int y, int size, Component text, Runnable action) {
        addRenderableWidget(Button.builder(text, b -> action.run())
                .bounds(width / 2 + offset, height / 2 + y, size, 20).build());
    }

    private void switchTo(int step) {
        index = Math.floorMod(index + step, views.size());
        confirm = false;
        rebuildWidgets();
    }

    private void submit(Action action) {
        PacketDistributor.sendToServer(action);
        onClose();
    }

    @Override
    protected void init() {
        var view = selected();
        button(59, 44, 74, label("close"), this::onClose);
        if (view == null) {
            return;
        }
        if (views.size() > 1) {
            button(-133, -64, 24, Component.literal("<"), () -> switchTo(-1));
            button(109, -64, 24, Component.literal(">"), () -> switchTo(1));
        }
        if (mode == Mode.MINE) {
            button(-133, 44, 188, label(confirm ? "confirm" : "delete"), () -> {
                if (confirm) {
                    PacketDistributor.sendToServer(new Action(Command.DELETE, view.id()));
                } else {
                    confirm = true;
                    rebuildWidgets();
                }
            });
        } else {
            locked = view.locked();
            if (!locked) {
                button(-133, 44, 92, label("positive"), () -> submit(new Action(Command.POSITIVE, view.id())));
                button(-37, 44, 92, label("negative"), () -> submit(new Action(Command.NEGATIVE, view.id())));
            }
        }
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive()) {
            onClose();
        } else if (mode == Mode.UPSERT) {
            View v = selected();
            if (v == null || !v.ground().reachable(minecraft.player, Ground.READ_DISTANCE)) {
                onClose();
            } else if (v.locked() != locked) {
                rebuildWidgets();
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partial) {
        int x = width / 2;
        int y = height / 2;
        gui.fillGradient(x - 148, y - 76, x + 148, y + 76, 0xe21b1713, 0xe80e0c0b);
        gui.fill(x - 148, y - 76, x + 148, y - 75, 0xffca9758);
        gui.fill(x - 148, y + 75, x + 148, y + 76, 0xff91653c);
        gui.drawCenteredString(font, title, x, y - 61, 0xffffce85);
        var view = selected();
        if (view == null) {
            gui.drawCenteredString(font, label("empty"), x, y - 6, 0xffd2c5ae);
            return;
        }
        gui.drawCenteredString(font, (index + 1) + " / " + views.size(), x, y - 44, 0xffbba385);
        var rows = font.split(view.text().display(), 276);
        int top = y - 10 - rows.size() * 5;
        for (var row : rows) {
            gui.drawCenteredString(font, row, x, top, 0xffffe7ba);
            top += 10;
        }
        gui.drawCenteredString(font, label("counts", view.useful(), view.useless()), x, y + 24, 0xffd2c5ae);
        if (mode != Mode.MINE && view.locked()) {
            gui.drawCenteredString(font, label("locked"), x - 42, y + 49, 0xffbba385);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
