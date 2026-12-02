package pt.banksheists;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

final class HeistData extends SavedData {
    static final int SLOTS = 27;
    static final int TICKS_PER_STAR = 15 * 60 * 20;
    final Map<Site, Vault> vaults = new LinkedHashMap<>();
    final Map<UUID, Case> cases = new LinkedHashMap<>();

    record Site(String dimension, BlockPos pos) {
        static Site at(ServerPlayer p, BlockPos pos) {
            return new Site(p.level().dimension().location().toString(), pos.immutable());
        }
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("world", dimension);
            t.putLong("pos", pos.asLong());
            return t;
        }
        static Site load(CompoundTag t) {
            return new Site(t.getString("world"), BlockPos.of(t.getLong("pos")));
        }
    }

    static final class Vault {
        final UUID owner;
        String name = "Personal vault";
        int boundary = 16;
        final Map<UUID, Integer> access = new LinkedHashMap<>();
        final ItemStack[] items = new ItemStack[SLOTS];
        final int[] priorities = new int[SLOTS];
        final List<ItemStack> recovered = new ArrayList<>();
        Vault(UUID owner) { this.owner = owner; Arrays.fill(items, ItemStack.EMPTY); }
        int permissions(UUID id) { return owner.equals(id) ? 3 : access.getOrDefault(id, 0); }
        void restore(List<Loot> loot) {
            for (Loot l : loot) {
                ItemStack current = items[l.slot()];
                if (current.isEmpty()) items[l.slot()] = l.stack().copy();
                else if (ItemStack.isSameItemSameComponents(current, l.stack()) &&
                        current.getCount() + l.stack().getCount() <= current.getMaxStackSize())
                    current.grow(l.stack().getCount());
                else recovered.add(l.stack().copy());
            }
        }
        CompoundTag save(HolderLookup.Provider lookup) {
            CompoundTag t = new CompoundTag();
            t.putUUID("owner", owner);
            t.putString("name", name);
            t.putInt("boundary", boundary);
            t.putIntArray("priorities", priorities);
            t.put("items", stacks(items, lookup));
            ListTag list = new ListTag();
            access.forEach((id, rights) -> {
                CompoundTag entry = new CompoundTag();
                entry.putUUID("player", id);
                entry.putInt("rights", rights);
                list.add(entry);
            });
            t.put("access", list);
            t.put("recovered", stacks(recovered.toArray(ItemStack[]::new), lookup));
            return t;
        }
        static Vault load(CompoundTag t, HolderLookup.Provider lookup) {
            Vault v = new Vault(t.getUUID("owner"));
            v.name = t.getString("name");
            v.boundary = t.contains("boundary") ? t.getInt("boundary") : 16;
            int[] priorities = t.getIntArray("priorities");
            System.arraycopy(priorities, 0, v.priorities, 0, Math.min(priorities.length, SLOTS));
            for (Loot l : readStacks(t.getList("items", Tag.TAG_COMPOUND), lookup))
                if (l.slot() >= 0 && l.slot() < SLOTS) v.items[l.slot()] = l.stack();
            for (Tag tag : t.getList("access", Tag.TAG_COMPOUND)) {
                CompoundTag u = (CompoundTag)tag;
                v.access.put(u.getUUID("player"), u.getInt("rights"));
            }
            for (Loot l : readStacks(t.getList("recovered", Tag.TAG_COMPOUND), lookup)) v.recovered.add(l.stack());
            return v;
        }
    }

    record Loot(int slot, ItemStack stack) {}
    enum Status { HIDDEN, ACTIVE, AVAILABLE, RETURNED, CLAIMED }
    static final class Case {
        final UUID id, thief;
        final Site site;
        final List<Loot> loot;
        final long amount, stolenAt;
        final String currency, name, race, armor;
        final int initial, duration;
        Status status;
        int remaining;
        boolean burned;
        String capturedBy = "";
        net.minecraft.world.item.component.ResolvableProfile portrait;

        long rewardLimit() { return initial*1000L; }
        Site clue;
        final Set<UUID> hunters = new HashSet<>();

        Case(UUID id, UUID thief, Site site, List<Loot> loot, long amount, long stolenAt,
             String currency, String name, String race, String armor, int initial, int duration) {
            this.id=id; this.thief=thief; this.site=site; this.loot=List.copyOf(loot);
            this.amount=amount; this.stolenAt=stolenAt; this.currency=currency; this.name=name;
            this.race=race; this.armor=armor; this.initial=initial; this.duration=duration;
            this.status=amount>0?Status.ACTIVE:Status.HIDDEN;
            this.remaining=initial*TICKS_PER_STAR;
        }
        boolean active() { return status==Status.ACTIVE; }
        int stars() { return active() ? (remaining+TICKS_PER_STAR-1)/TICKS_PER_STAR : 0; }
        CompoundTag save(HolderLookup.Provider lookup) {
            CompoundTag t=new CompoundTag();
            t.putUUID("id",id); t.putUUID("thief",thief); t.put("site",site.save());
            t.putLong("amount",amount); t.putLong("stolenAt",stolenAt);
            t.putString("currency",currency); t.putString("name",name); t.putString("race",race);
            t.putString("armor",armor); t.putInt("initial",initial); t.putInt("duration",duration);
            t.putInt("remaining",remaining); t.putString("status",status.name()); t.putBoolean("burned",burned);
            if(!capturedBy.isEmpty())t.putString("capturedBy",capturedBy);
            if(portrait!=null)t.put("portrait",PosterEntity.encodeProfile(portrait));
            if(clue!=null)t.put("clue",clue.save());
            ListTag list=new ListTag();
            for(Loot l:loot)list.add(stackTag(l.slot(),l.stack(),lookup));
            t.put("loot",list);
            ListTag accepted=new ListTag();
            for(UUID hunter:hunters)accepted.add(StringTag.valueOf(hunter.toString()));
            t.put("hunters",accepted);
            return t;
        }
        static Case load(CompoundTag t, HolderLookup.Provider lookup) {
            Case c=new Case(t.getUUID("id"),t.getUUID("thief"),Site.load(t.getCompound("site")),
                readStacks(t.getList("loot",Tag.TAG_COMPOUND),lookup),t.getLong("amount"),t.getLong("stolenAt"),
                t.getString("currency"),t.getString("name"),t.getString("race"),t.getString("armor"),
                t.getInt("initial"),t.getInt("duration"));
            c.remaining=t.getInt("remaining"); c.status=Status.valueOf(t.getString("status"));
            c.capturedBy=t.getString("capturedBy");c.portrait=PosterEntity.readProfile(t);
            c.burned=t.getBoolean("burned"); if(t.contains("clue"))c.clue=Site.load(t.getCompound("clue"));
            for(Tag hunter:t.getList("hunters",Tag.TAG_STRING))c.hunters.add(UUID.fromString(hunter.getAsString()));
            return c;
        }
    }

    static HeistData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new SavedData.Factory<>(HeistData::new, HeistData::load, null), "banksheists");
    }
    @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider lookup) {
        ListTag v=new ListTag(),c=new ListTag();
        vaults.forEach((site,vault)->{
            CompoundTag entry=vault.save(lookup); entry.put("site",site.save()); v.add(entry);
        });
        cases.values().forEach(b->c.add(b.save(lookup))); t.put("vaults",v); t.put("cases",c);
        return t;
    }
    private static HeistData load(CompoundTag t, HolderLookup.Provider lookup) {
        HeistData data=new HeistData();
        for(Tag item:t.getList("vaults",Tag.TAG_COMPOUND)){
            CompoundTag entry=(CompoundTag)item;
            data.vaults.put(Site.load(entry.getCompound("site")),Vault.load(entry,lookup));
        }
        for(Tag item:t.getList("cases",Tag.TAG_COMPOUND)){
            Case c=Case.load((CompoundTag)item,lookup);data.cases.put(c.id,c);
        }
        return data;
    }
    static ListTag stacks(ItemStack[] items,HolderLookup.Provider lookup) {
        ListTag result=new ListTag();
        for(int i=0;i<items.length;i++)if(!items[i].isEmpty()) result.add(stackTag(i,items[i],lookup));
        return result;
    }
    static CompoundTag stackTag(int index,ItemStack stack,HolderLookup.Provider lookup) {
        CompoundTag t=new CompoundTag();t.putInt("slot",index);t.put("stack",stack.save(lookup));return t;
    }
    static List<Loot> readStacks(ListTag list,HolderLookup.Provider lookup) {
        List<Loot> result=new ArrayList<>();
        for(Tag tag:list){CompoundTag t=(CompoundTag)tag;
            ItemStack.parse(lookup,t.get("stack")).ifPresent(stack->result.add(new Loot(t.getInt("slot"),stack)));
        }
        return result;
    }
}
