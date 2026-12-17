package org.yfao.message;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.yfao.wol;

/** 拼句共用同一份词槽和配对表。存档保存稳定英文键，不保存列表序号或显示文本。 */
public final class Phrases {
    public static final String PREFIX = "message." + wol.MODID + ".";
    public static final List<String> LINKS = List.of("stop", "but", "so", "even", "still");
    private static final List<String> DIRECTIONS = List.of("ahead", "behind", "left", "right", "above", "below", "end", "across", "bed", "wall", "feet",
            "field");
    private static final List<String> PLACES = List.of("here", "start", "fork", "wheat", "bridge", "well", "post", "spawn");
    private static final List<String> DISTANCES = List.of("step", "three", "block", "two", "half", "leap", "lastbend");
    private static final List<String> THINGS = List.of("path", "return", "exit", "short", "ledge", "door", "ladder", "broken", "water", "puddle",
            "wetdoor", "light", "torch", "fire", "boat", "bucket", "boots", "shovel", "shield",
            "potion", "pearl", "wings", "friend", "gills", "chest", "prints", "ownprints",
            "sign", "second", "arrow", "previous", "lasttorch");
    private static final List<String> ACTIONS = List.of("sprint", "jump", "sneak", "reverse", "turn", "detour", "hug", "ridge", "retrace", "gaze",
            "down", "up", "once", "wait", "count", "behindyou", "rest", "snuff", "dig", "pour",
            "trust", "follow", "mark");
    private static final List<String> EITHER = Stream.concat(THINGS.stream(), ACTIONS.stream()).toList();
    private static final List<String> DANGERS = List.of("ground", "back", "retreat", "landing", "corner", "steps", "echo", "shadow", "signs", "messages",
            "company");
    private static final Map<String, List<String>> DETAILS = Map.ofEntries(
            Map.entry("ground", List.of("return", "last")),
            Map.entry("back", List.of("rear", "shadow")),
            Map.entry("retreat", List.of("first", "last")),
            Map.entry("landing", List.of("ground", "last")),
            Map.entry("corner", List.of("blind", "back")),
            Map.entry("steps", List.of("own", "rear", "extra")),
            Map.entry("echo", List.of("own", "extra")),
            Map.entry("shadow", List.of("own", "rear")),
            Map.entry("signs", List.of("second", "post")),
            Map.entry("messages", List.of("prev", "this")),
            Map.entry("company", List.of("quiet", "rear")));

    private Phrases() {}

    public enum Slot {
        DIRECTION("direction", DIRECTIONS), PLACE("place", PLACES), DISTANCE("distance", DISTANCES),
        THING("thing", THINGS), ACTION("action", ACTIONS), EITHER_SLOT("either", EITHER),
        DANGER("danger", DANGERS), DETAIL("detail", List.of()), NONE("", List.of());

        private final String key;
        private final List<String> choices;

        Slot(String key, List<String> choices) {
            this.key = key;
            this.choices = choices;
        }

        public Component title() {
            return label("slot." + key);
        }

        /** 补语只能从当前危险词对应的列表中选取。 */
        public List<String> options(String first) {
            return this == DETAIL ? DETAILS.getOrDefault(first, List.of()) : choices;
        }
    }

    public enum Form {
        HINT("hint", Slot.DIRECTION, Slot.THING),
        ABSENT("absent", Slot.DIRECTION, Slot.THING),
        MIND("mind", Slot.DANGER, Slot.NONE),
        WARN("warn", Slot.DANGER, Slot.DETAIL),
        TRY("try", Slot.ACTION, Slot.NONE),
        THEN("then", Slot.ACTION, Slot.ACTION),
        SPOT("spot", Slot.ACTION, Slot.NONE),
        NEED("need", Slot.THING, Slot.NONE),
        WISH("wish", Slot.THING, Slot.NONE),
        THANKS("thanks", Slot.EITHER_SLOT, Slot.NONE),
        USE("use", Slot.EITHER_SLOT, Slot.NONE),
        USEFUL("useful", Slot.EITHER_SLOT, Slot.NONE),
        ONLY("only", Slot.ACTION, Slot.NONE),
        AGAIN("again", Slot.PLACE, Slot.NONE),
        MORE("more", Slot.DISTANCE, Slot.DIRECTION),
        LOST("lost", Slot.THING, Slot.THING);

        public static final List<Form> ALL = List.of(values());
        private final String id;
        public final Slot left;
        public final Slot right;

        Form(String id, Slot left, Slot right) {
            this.id = id;
            this.left = left;
            this.right = right;
        }

        public Component pattern() {
            return label("form." + id, left.title(), right == Slot.NONE ? Component.empty() : right.title());
        }

        public Clause initial() {
            return withLeft(left.options("").getFirst(), "");
        }

        /** 换首词后只保留仍然适配的后词。 */
        public Clause withLeft(String first, String previous) {
            var options = right.options(first);
            String next = options.isEmpty() ? "" : options.contains(previous) ? previous : options.getFirst();
            return new Clause(this, first, next);
        }
    }

    public record Clause(Form form, String left, String right) {
        /** 一句最多三个短键，沿用原有 32 字符的网络字段。 */
        public String encode() {
            return form.id + ":" + left + (right.isEmpty() ? "" : ":" + right);
        }

        private static Clause decode(String line) {
            String[] parts = line.split(":", -1);
            if (parts.length != 2 && parts.length != 3) {
                return null;
            }
            for (var form : Form.ALL) {
                if (!form.id.equals(parts[0]) || !form.left.options("").contains(parts[1])) {
                    continue;
                }
                if (form.right == Slot.NONE) {
                    return parts.length == 2 ? new Clause(form, parts[1], "") : null;
                }
                if (parts.length == 3 && form.right.options(parts[1]).contains(parts[2])) {
                    return new Clause(form, parts[1], parts[2]);
                }
            }
            return null;
        }

        private MutableComponent display() {
            // 英文的名词位置使用动名词；中文按同一套动作词显示。
            String prefix = form.left == Slot.EITHER_SLOT && ACTIONS.contains(left) ? "verb." : "word.";
            return label("form." + form.id, label(prefix + left), right.isEmpty() ? Component.empty() : label("word." + right));
        }
    }

    public record Text(String first, String link, String second) {
        /** 服务端仅接收完整句式；旧短句和自然谏言专用键只用于读档。 */
        public boolean valid() {
            return Clause.decode(first) != null && (link.isEmpty() ? second.isEmpty()
                    : LINKS.contains(link) && Clause.decode(second) != null);
        }

        public Component display() {
            Clause a = Clause.decode(first);
            if (a == null) {
                var legacy = label(first);
                return link.isEmpty() ? legacy : legacy.append(label(link)).append(label(second));
            }
            Clause b = Clause.decode(second);
            if (link.isEmpty() || b == null) {
                return a.display();
            }
            boolean endsWithPause = a.form == Form.WISH || a.form == Form.AGAIN;
            return label((endsWithPause ? "pause." : "bridge.") + link, a.display(), b.display());
        }
    }

    public static MutableComponent label(String key, Object... args) {
        return Component.translatable(PREFIX + key, args);
    }
}
