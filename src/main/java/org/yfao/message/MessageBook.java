package org.yfao.message;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.yfao.wol;

/** 全服共用索引，按维度和区块查附近的谏言；只把匿名视图发送给客户端。 */
final class MessageBook extends SavedData {
    private record Bucket(String dimension, long chunk) {}
    static final int AUTHOR_LIMIT = 10;
    static final class Entry {
        final UUID id;
        final String dimension;
        final Ground ground;
        final UUID author;
        final Phrases.Text text;
        final Set<UUID> votes = new HashSet<>();
        int positive;

        Entry(UUID id, String dimension, Ground ground, UUID author, Phrases.Text text) {
            this.id = id;
            this.dimension = dimension;
            this.ground = ground;
            this.author = author;
            this.text = text;
        }

        MessagePackets.View view(UUID viewer) {
            return new MessagePackets.View(id, ground, text, positive, votes.size() - positive,
                    viewer.equals(author) || votes.contains(viewer));
        }
    }

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private final Map<Bucket, List<Entry>> chunks = new HashMap<>();
    private final Map<UUID, List<Entry>> authors = new HashMap<>();
    private final Map<UUID, Long> nextHeal = new HashMap<>();

    static MessageBook get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new Factory<>(MessageBook::new, MessageBook::load, null), wol.MODID + "_ground_messages");
    }

    static String dimension(ServerLevel level) {
        return level.dimension().location().toString();
    }

    private Bucket bucket(Entry e) {
        return new Bucket(e.dimension, new ChunkPos(e.ground.pos()).toLong());
    }

    Entry find(UUID id) {
        return entries.get(id);
    }

    List<Entry> in(ServerLevel level, ChunkPos chunk) {
        return chunks.getOrDefault(new Bucket(dimension(level), chunk.toLong()), List.of());
    }

    List<Entry> by(UUID author) {
        return authors.getOrDefault(author, List.of());
    }

    boolean allowed(ServerLevel level, Ground site, boolean natural) {
        ChunkPos chunk = new ChunkPos(site.pos());
        int radius = natural ? 2 : 0;
        String dim = dimension(level);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                var key = new Bucket(dim, ChunkPos.asLong(chunk.x + dx, chunk.z + dz));
                for (Entry other : chunks.getOrDefault(key, List.of())) {
                    if (site.pos().equals(other.ground.pos()) || natural
                            && site.center().distanceToSqr(other.ground.center()) < 24 * 24) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    Entry add(ServerLevel level, Ground site, UUID author, Phrases.Text text) {
        Entry e = new Entry(UUID.randomUUID(), dimension(level), site, author, text);
        index(e);
        setDirty();
        return e;
    }

    private void index(Entry e) {
        entries.put(e.id, e);
        chunks.computeIfAbsent(bucket(e), key -> new ArrayList<>()).add(e);
        if (e.author != null) {
            authors.computeIfAbsent(e.author, key -> new ArrayList<>()).add(e);
        }
    }

    void remove(Entry e) {
        if (entries.remove(e.id) == null) {
            return;
        }
        Bucket key = bucket(e);
        if (chunks.get(key).remove(e) && chunks.get(key).isEmpty()) {
            chunks.remove(key);
        }
        if (e.author != null && authors.get(e.author).remove(e) && authors.get(e.author).isEmpty()) {
            authors.remove(e.author);
        }
        setDirty();
    }

    boolean vote(Entry e, UUID voter, boolean positive) {
        if (voter.equals(e.author) || !e.votes.add(voter)) {
            return false;
        }
        if (positive) {
            e.positive++;
        }
        setDirty();
        return true;
    }

    boolean takeHeal(UUID author, long time) {
        if (time < nextHeal.getOrDefault(author, 0L)) {
            return false;
        }
        nextHeal.put(author, time + 1200);
        setDirty();
        return true;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        ListTag items = new ListTag();
        for (Entry e : entries.values()) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", e.id);
            tag.putString("Dimension", e.dimension);
            Ground g = e.ground;
            tag.putLong("Pos", g.pos().asLong());
            tag.putDouble("X", g.center().x);
            tag.putDouble("Y", g.center().y);
            tag.putDouble("Z", g.center().z);
            tag.putDouble("Width", g.width());
            tag.putDouble("Depth", g.depth());
            if (e.author != null) {
                tag.putUUID("Author", e.author);
            }
            tag.putString("First", e.text.first());
            tag.putString("Link", e.text.link());
            tag.putString("Second", e.text.second());
            tag.putInt("Positive", e.positive);
            ListTag votes = new ListTag();
            e.votes.forEach(id -> votes.add(net.minecraft.nbt.NbtUtils.createUUID(id)));
            tag.put("Votes", votes);
            items.add(tag);
        }
        root.put("Entries", items);
        CompoundTag cooldowns = new CompoundTag();
        nextHeal.forEach((id, time) -> cooldowns.putLong(id.toString(), time));
        root.put("Cooldowns", cooldowns);
        return root;
    }

    private static MessageBook load(CompoundTag root, HolderLookup.Provider registries) {
        MessageBook book = new MessageBook();
        for (Tag raw : root.getList("Entries", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            Ground g = new Ground(BlockPos.of(t.getLong("Pos")), new Vec3(t.getDouble("X"), t.getDouble("Y"),
                    t.getDouble("Z")), t.getDouble("Width"), t.getDouble("Depth"));
            var words = new Phrases.Text(t.getString("First"), t.getString("Link"), t.getString("Second"));
            Entry e = new Entry(t.getUUID("Id"), t.getString("Dimension"), g,
                    t.hasUUID("Author") ? t.getUUID("Author") : null, words);
            for (Tag vote : t.getList("Votes", Tag.TAG_INT_ARRAY)) {
                e.votes.add(net.minecraft.nbt.NbtUtils.loadUUID(vote));
            }
            e.positive = t.getInt("Positive");
            book.index(e);
        }
        CompoundTag cooldowns = root.getCompound("Cooldowns");
        for (String key : cooldowns.getAllKeys()) {
            book.nextHeal.put(UUID.fromString(key), cooldowns.getLong(key));
        }
        return book;
    }
}
