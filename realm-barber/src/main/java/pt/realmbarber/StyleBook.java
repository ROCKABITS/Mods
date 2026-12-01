package pt.realmbarber;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

final class StyleBook extends SavedData {
    private static final long TICKS_PER_DAY = 24_000L;
    private record WornCut(Hair hair, long growthTime) {}

    private final Map<UUID, WornCut> styles = new HashMap<>();
    final CutLibrary library = new CutLibrary();

    static StyleBook get(MinecraftServer server) {
        return server.overworld()
                .getDataStorage()
                .computeIfAbsent(
                        new Factory<>(StyleBook::new, StyleBook::load, null), "realmbarber_styles");
    }

    Hair worn(UUID id) {
        var cut = styles.get(id);
        return cut == null ? null : cut.hair;
    }

    void equip(UUID id, Hair hair, long dayTime) {
        styles.put(id, new WornCut(hair.copy(), Math.max(0, dayTime)));
        setDirty();
    }

    boolean grow(UUID id, long dayTime) {
        var cut = styles.get(id);
        if (cut == null) return false;
        long now = Math.max(0, dayTime);
        long last = cut.growthTime;
        if (last < 0 || last > now) {
            styles.put(id, new WornCut(cut.hair, now));
            setDirty();
            return false;
        }
        long elapsed = now - last;
        long days = elapsed / TICKS_PER_DAY;
        if (days == 0) return false;
        styles.put(id, new WornCut(cut.hair, now - elapsed % TICKS_PER_DAY));
        setDirty();
        return cut.hair.growNaturally((int) Math.min(days, Hair.MAX));
    }

    static StyleBook load(CompoundTag tag, HolderLookup.Provider lookup) {
        var b = new StyleBook();
        for (Tag entry : tag.getList("Clients", Tag.TAG_COMPOUND)) {
            var e = (CompoundTag) entry;
            if (e.hasUUID("Id")) {
                long growthTime = e.contains("GrowthTime", Tag.TAG_LONG) ? e.getLong("GrowthTime") : -1;
                b.styles.put(e.getUUID("Id"), new WornCut(Hair.load(e), growthTime));
            }
        }
        b.library.load(tag);
        return b;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        ListTag list = new ListTag();
        styles.forEach(
                (id, cut) -> {
                    var t = cut.hair.save();
                    t.putUUID("Id", id);
                    if (cut.growthTime >= 0) t.putLong("GrowthTime", cut.growthTime);
                    list.add(t);
                });
        tag.put("Clients", list);
        library.save(tag);
        return tag;
    }
}
