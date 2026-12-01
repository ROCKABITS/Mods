package pt.realmbarber;

import net.minecraft.nbt.CompoundTag;
import java.util.ArrayList;
import java.util.List;

final class Clippings {
    private static final int FLOOR_LIMIT = 48, CAPE_LIMIT = 22;
    private final List<Integer> floor = new ArrayList<>(), cape = new ArrayList<>();
    private final List<Integer> floorView = java.util.Collections.unmodifiableList(floor);
    private final List<Integer> capeView = java.util.Collections.unmodifiableList(cape);

    List<Integer> floor() {
        return floorView;
    }

    List<Integer> cape() {
        return capeView;
    }

    boolean add(List<Integer> cut, boolean ontoCape) {
        int before = floor.size() + cape.size();
        for (int colour : cut) {
            int total = floor.size() + cape.size();
            if (ontoCape && cape.size() < CAPE_LIMIT
                    && (total % 3 != 2 || floor.size() == FLOOR_LIMIT)) cape.add(colour);
            else if (floor.size() < FLOOR_LIMIT) floor.add(colour);
        }
        return before != floor.size() + cape.size();
    }

    boolean shake() {
        if (cape.isEmpty()) return false;
        add(cape, false);
        cape.clear();
        return true;
    }

    boolean sweep() {
        if (floor.isEmpty()) return false;
        floor.clear();
        return true;
    }

    CompoundTag save() {
        var tag = new CompoundTag();
        if (!floor.isEmpty()) tag.putIntArray("Floor", floor);
        if (!cape.isEmpty()) tag.putIntArray("Cape", cape);
        return tag;
    }

    void load(CompoundTag tag) {
        loadColours(floor, tag.getIntArray("Floor"), FLOOR_LIMIT);
        loadColours(cape, tag.getIntArray("Cape"), CAPE_LIMIT);
    }

    private static void loadColours(List<Integer> to, int[] from, int limit) {
        to.clear();
        for (int i = 0; i < Math.min(from.length, limit); i++) to.add(from[i] & 0xffffff);
    }
}
