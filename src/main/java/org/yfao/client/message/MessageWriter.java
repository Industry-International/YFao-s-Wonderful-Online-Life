package org.yfao.client.message;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.yfao.message.MessagePackets.Action;
import org.yfao.message.MessagePackets.Command;
import org.yfao.message.Phrases;
import org.yfao.message.Phrases.Clause;
import org.yfao.message.Phrases.Form;
import org.yfao.message.Phrases.Slot;

import static org.yfao.message.Phrases.label;

/** 只在本地编辑，落笔时才把两句和连接方式一起提交。 */
final class MessageWriter extends Screen {
    private static final int ROWS = 7;
    private static final List<String> LINKS = java.util.stream.Stream.concat(
            java.util.stream.Stream.of(""), Phrases.LINKS.stream()).toList();

    private final UUID draft;
    private final Clause[] lines = {Form.HINT.initial(), Form.TRY.initial()};
    private int active;
    private String link = "";
    private int half;
    private Picker<?> picker;

    MessageWriter(UUID draft) {
        super(label("write"));
        this.draft = draft;
    }

    private Phrases.Text text() {
        return new Phrases.Text(lines[0].encode(), link, link.isEmpty() ? "" : lines[1].encode());
    }

    private void button(int x, int y, int w, Component caption, Runnable click) {
        addRenderableWidget(Button.builder(caption, b -> click.run())
                .bounds(width / 2 + x, height / 2 + y, w, 20).build());
    }

    private void refresh() {
        picker = null;
        rebuildWidgets();
    }

    private void edit(int index) {
        active = index;
        if (active == 1 && link.isEmpty()) {
            link = "stop";
        }
        refresh();
    }

    private static Component joinName(String key) {
        return label(key.isEmpty() ? "none" : "join." + key);
    }

    @Override
    protected void init() {
        half = Math.min(198, width / 2 - 17);
        if (picker != null) {
            picker.drawButtons();
            return;
        }
        int unit = (half * 2 - 8) / 3;
        button(-half, -74, unit, label("editor.first").withColor(active == 0 ? 0xffd184 : 0xffffff), () -> edit(0));
        button(-half + unit + 4, -74, unit, joinName(link), () ->
                choose(label("editor.link"), LINKS, link, 1, MessageWriter::joinName, choice -> {
                    if (choice.isEmpty()) {
                        active = 0;
                    } else if (link.isEmpty()) {
                        active = 1;
                    }
                    link = choice;
                }));
        button(half - unit, -74, unit, label(link.isEmpty() ? "editor.add" : "editor.second")
                .withColor(active == 1 ? 0xffd184 : 0xffffff), () -> edit(1));

        Clause line = lines[active];
        Form form = line.form();
        button(-half, -46, 2 * half, pattern(form), () ->
                choose(label("editor.form"), Form.ALL, form, 1, MessageWriter::pattern,
                        chosen -> lines[active] = chosen == form ? line : chosen.initial()));
        boolean two = form.right != Slot.NONE;
        word(-half, two ? half - 2 : 2 * half, form.left, line.left(),
                key -> lines[active] = form.withLeft(key, line.right()));
        if (two) {
            word(2, half - 2, form.right, line.right(),
                    key -> lines[active] = new Clause(form, line.left(), key));
        }
        button(-half, 76, 2 * half - 82, label("post"), () -> {
            PacketDistributor.sendToServer(new Action(Command.POST, draft, text()));
            onClose();
        });
        button(half - 78, 76, 78, label("close"), this::onClose);
    }

    private static Component pattern(Form form) {
        return label("editor.number", form.ordinal() + 1, form.pattern());
    }

    private void word(int x, int w, Slot slot, String selected, Consumer<String> apply) {
        var field = label("editor.field", slot.title(), label("word." + selected));
        button(x, -21, w, field, () -> choose(label("editor.select", slot.title()),
                slot.options(lines[active].left()), selected, 2, key -> label("word." + key), apply));
    }

    private <T> void choose(Component heading, List<T> choices, T selected, int columns,
                            Function<T, Component> name, Consumer<T> apply) {
        picker = new Picker<>(heading, choices, selected, columns, name, apply);
        rebuildWidgets();
    }

    private final class Picker<T> {
        private final Component heading;
        private final List<T> options;
        private final T selected;
        private final int columns;
        private final Function<T, Component> name;
        private final Consumer<T> apply;
        private final int pages;
        private int page;

        Picker(Component heading, List<T> options, T selected, int columns,
               Function<T, Component> name, Consumer<T> apply) {
            this.heading = heading;
            this.options = options;
            this.selected = selected;
            this.columns = columns;
            this.name = name;
            this.apply = apply;
            pages = Math.ceilDiv(options.size(), ROWS * columns);
            page = options.indexOf(selected) / (ROWS * columns);
        }

        void turn(int step) {
            page = Math.floorMod(page + step, pages);
            rebuildWidgets();
        }

        void drawButtons() {
            int start = page * ROWS * columns;
            int w = columns == 1 ? half * 2 : half - 2;
            for (int i = 0; i < ROWS * columns && start + i < options.size(); i++) {
                T option = options.get(start + i);
                var caption = name.apply(option).copy();
                if (selected.equals(option)) {
                    caption.withColor(0xffd184);
                }
                button(-half + (i % columns) * (w + 4), -79 + (i / columns) * 22, w, caption, () -> {
                    apply.accept(option);
                    refresh();
                });
            }
            if (pages > 1) {
                button(-half, 79, 30, Component.literal("<"), () -> turn(-1));
                button(half - 30, 79, 30, Component.literal(">"), () -> turn(1));
            }
            button(-52, 79, 104, label("editor.back"), MessageWriter.this::refresh);
        }
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float delta) {
        int x = width / 2;
        int y = height / 2;
        int edge = half + 10;
        gui.fillGradient(x - edge, y - 109, x + edge, y + 109, 0xf01b1713, 0xf50e0c0b);
        gui.fill(x - edge, y - 109, x + edge, y - 108, 0xffca9758);
        gui.fill(x - edge, y + 108, x + edge, y + 109, 0xff91653c);
        gui.drawCenteredString(font, picker == null ? title : picker.heading, x, y - 97, 0xffffce85);
        if (picker != null) {
            if (picker.pages > 1) {
                gui.drawString(font, label("editor.page", picker.page + 1, picker.pages), x + half - 40, y - 97, 0xffd2c5ae);
            }
            return;
        }
        gui.fill(x - half, y + 9, x + half, y + 65, 0x62000000);
        var rows = font.split(text().display(), 2 * half - 12);
        int top = y + 38 - rows.size() * 5;
        for (var row : rows) {
            gui.drawCenteredString(font, row, x, top, 0xffffe7ba);
            top += 10;
        }
    }

    @Override
    public void onClose() {
        if (picker == null) {
            super.onClose();
        } else {
            refresh();
        }
    }

    @Override
    public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive()) {
            super.onClose();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
