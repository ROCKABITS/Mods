package pt.realmbarber;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.*;

final class CutLibrary {
    static final int CAPACITY = 24;
    private static final int KEY_LENGTH = 12;
    private final Map<String, Cut> cuts = new HashMap<>();
    private final Map<UUID, Set<String>> collections = new HashMap<>();

    record Cut(String key, String name, Hair hair) {
        Cut {
            hair = hair.copy();
        }

        @Override
        public Hair hair() {
            return hair.copy();
        }

        CompoundTag tag() {
            var tag = new CompoundTag();
            tag.putString("Key", key);
            tag.putString("Name", name);
            tag.put("Hair", hair.save());
            return tag;
        }
    }

    private Set<String> keys(UUID player) {
        return collections.getOrDefault(player, Set.of());
    }

    List<Cut> list(UUID player) {
        return keys(player).stream().map(cuts::get).toList();
    }

    Cut find(String key) {
        return cuts.get(normalize(key));
    }

    Cut resolve(UUID player, String code) {
        String reference = code.strip();
        if (reference.length() == KEY_LENGTH) return find(reference);
        var portable = PortableCut.decode(reference);
        if (portable == null) return null;
        for (var key : keys(player)) {
            var stored = cuts.get(key);
            if (stored.name().equals(portable.name()) && stored.hair.same(portable.hair()))
                return stored;
        }
        return new Cut("", portable.name(), portable.hair());
    }

    boolean full(UUID player) {
        return keys(player).size() >= CAPACITY;
    }

    boolean contains(UUID player, Cut cut) {
        return keys(player).contains(cut.key());
    }

    static boolean validName(String name) {
        return !name.isBlank() && name.length() <= 32 && name.chars().noneMatch(Character::isISOControl);
    }

    Cut save(UUID player, String name, Hair hair) {
        name = name.strip();
        if (!validName(name) || full(player)) return null;
        String key;
        do {
            key = UUID.randomUUID().toString().replace("-", "").substring(0, KEY_LENGTH);
        } while (cuts.containsKey(key));
        var cut = new Cut(key, name, hair);
        cuts.put(key, cut);
        collect(player, cut);
        return cut;
    }

    boolean collect(UUID player, Cut cut) {
        if (contains(player, cut)) return true;
        if (full(player)) return false;
        collections.computeIfAbsent(player, id -> new LinkedHashSet<>()).add(cut.key());
        return true;
    }

    boolean remove(UUID player, Cut cut) {
        var collection = collections.get(player);
        if (collection == null || !collection.remove(cut.key())) return false;
        if (collection.isEmpty()) collections.remove(player);
        if (collections.values().stream().noneMatch(keys -> keys.contains(cut.key())))
            cuts.remove(cut.key());
        return true;
    }

    void save(CompoundTag root) {
        var catalog = new ListTag();
        cuts.values().forEach(cut -> catalog.add(cut.tag()));
        root.put("SavedCuts", catalog);

        var libraries = new ListTag();
        collections.forEach((player, keys) -> {
            var entry = new CompoundTag();
            entry.putUUID("Owner", player);
            var refs = new ListTag();
            keys.forEach(key -> refs.add(net.minecraft.nbt.StringTag.valueOf(key)));
            entry.put("Keys", refs);
            libraries.add(entry);
        });
        root.put("CutLibraries", libraries);
    }

    void load(CompoundTag root) {
        for (var entry : root.getList("SavedCuts", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) entry;
            String key = normalize(tag.getString("Key")), name = tag.getString("Name");
            if (key.matches("[0-9a-f]{12}") && validName(name) && tag.contains("Hair", Tag.TAG_COMPOUND))
                cuts.putIfAbsent(key, new Cut(key, name, Hair.load(tag.getCompound("Hair"))));
        }
        for (var entry : root.getList("CutLibraries", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) entry;
            if (!tag.hasUUID("Owner")) continue;
            var player = tag.getUUID("Owner");
            for (var key : tag.getList("Keys", Tag.TAG_STRING)) {
                var cut = find(key.getAsString());
                if (cut != null) collect(player, cut);
            }
        }
        var referenced = new HashSet<String>();
        collections.values().forEach(referenced::addAll);
        cuts.keySet().retainAll(referenced);
    }

    private static String normalize(String key) {
        return key.strip().toLowerCase(Locale.ROOT);
    }
}
