package pt.realmbarber;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.*;

final class StyleBook extends SavedData {
    final Map<UUID, Hair> styles = new HashMap<>();
    final CutLibrary library = new CutLibrary();

    static StyleBook get(MinecraftServer server) {
        return server.overworld()
                .getDataStorage()
                .computeIfAbsent(
                        new Factory<>(StyleBook::new, StyleBook::load, null), "realmbarber_styles");
    }

    private static StyleBook load(CompoundTag tag, HolderLookup.Provider lookup) {
        var b = new StyleBook();
        for (Tag entry : tag.getList("Clients", Tag.TAG_COMPOUND)) {
            var e = (CompoundTag) entry;
            if (e.hasUUID("Id")) b.styles.put(e.getUUID("Id"), Hair.load(e));
        }
        b.library.load(tag);
        return b;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
        ListTag list = new ListTag();
        styles.forEach(
                (id, h) -> {
                    var t = h.save();
                    t.putUUID("Id", id);
                    list.add(t);
                });
        tag.put("Clients", list);
        library.save(tag);
        return tag;
    }
}
