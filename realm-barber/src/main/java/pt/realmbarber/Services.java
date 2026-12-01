package pt.realmbarber;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;

public final class Services {
    private enum Phase {
        MODEL,
        QUOTE,
        INVITE,
        WORK,
        REVIEW
    }

    private static final Map<UUID, Visit> visits = new HashMap<>();
    private static final Map<UUID, Integer> libraryTicks = new HashMap<>();
    private static final UUID MIRROR = new UUID(0, 0);

    private static final class Visit {
        final UUID id = UUID.randomUUID(), barber, client;
        UUID assistant, pending, lastEditor;
        long pendingUntil;
        final StationData station;
        final ServerLevel level;
        final Direction initialFacing;
        final Deque<Hair> undo = new ArrayDeque<>();
        final Hair original;
        Hair draft;
        Phase phase;
        final boolean walletAvailable;
        HaircutPrice price;
        long touched, strokeTick = -1;
        final Map<UUID, Integer> edits = new HashMap<>();
        final Set<UUID> actorDirty = new HashSet<>();
        boolean watchDirty;
        String request = "";

        Visit(ServerPlayer b, ServerPlayer c, StationData st) {
            walletAvailable = c != null && ModList.get().isLoaded("cronicasrp");
            price = new HaircutPrice(walletAvailable, 0);
            barber = b.getUUID();
            client = c == null ? null : c.getUUID();
            level = b.serverLevel();
            station = st;
            initialFacing = st.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING);
            Hair initial = c == null ? st.hair : style(c);
            original = initial.copy();
            draft = initial.copy();
            phase = c == null ? Phase.WORK : Phase.QUOTE;
            touched = level.getGameTime();
        }

        ServerPlayer player(UUID id) {
            return id == null ? null : level.getServer().getPlayerList().getPlayer(id);
        }

        boolean valid() {
            BlockPos pos = station.getBlockPos();
            if (station.isRemoved()
                    || !nearby(player(barber))
                    || assistant != null && !nearby(player(assistant))
                    || !level.hasChunkAt(pos)
                    || level.getBlockEntity(pos) != station) return false;
            if (client == null) return true;
            var c = player(client);
            return c != null
                    && c.isAlive()
                    && c.getVehicle() instanceof BarberSeat seat
                    && seat.level() == level
                    && seat.anchor().equals(pos);
        }

        boolean nearby(ServerPlayer p) {
            return p != null && p.level() == level && p.isAlive() && !p.isSpectator()
                    && p.distanceToSqr(station.getBlockPos().getCenter()) <= 36;
        }

        boolean edits(UUID p) {
            return barber.equals(p) || p.equals(assistant);
        }

        boolean involves(UUID p) {
            return edits(p) || p.equals(client);
        }

        void begin(UUID actor) {
            if (actor.equals(lastEditor)) lastEditor = null;
        }

        void snapshot(UUID actor) {
            if (actor.equals(lastEditor)) return;
            if (undo.size() >= 24) undo.removeLast();
            undo.push(draft.copy());
            lastEditor = actor;
        }
    }

    private static Hair style(ServerPlayer p) {
        var hair = StyleBook.get(p.server).worn(p.getUUID());
        return hair == null ? new Hair() : hair;
    }

    private static boolean growWorn(ServerPlayer p) {
        UUID id = p.getUUID();
        if (visits.values().stream().anyMatch(v -> id.equals(v.client))) return false;
        var book = StyleBook.get(p.server);
        if (!book.grow(id, p.server.overworld().getDayTime())) return false;
        publish(p);
        return true;
    }

    private static void feedback(ServerPlayer p, String key) {
        if (p != null) p.displayClientMessage(Component.translatable("barber." + key), true);
    }

    private static CompoundTag view(String mode, UUID session, UUID subject, Hair hair) {
        CompoundTag tag = new CompoundTag();
        tag.putString("Mode", mode);
        tag.putUUID("Session", session);
        if (subject != null) tag.putUUID("Subject", subject);
        if (hair != null) tag.put("Hair", hair.save());
        return tag;
    }

    private static void show(Visit v, ServerPlayer p, String mode) {
        if (p == null) return;
        var t = view(mode, v.id, v.client, v.draft);
        t.putLong("Station", v.station.getBlockPos().asLong());
        t.putLong("Price", v.price.amount());
        t.putBoolean("Wallet", v.price.wallet());
        t.putBoolean("WalletAvailable", v.walletAvailable);
        t.putString("Request", v.request);
        t.putBoolean("Lead", v.barber.equals(p.getUUID()));
        t.putBoolean("Team", v.assistant != null);
        if (v.barber.equals(p.getUUID()) && v.player(v.pending) instanceof ServerPlayer requester) {
            t.putUUID("Pending", v.pending);
            t.putString("PendingName", requester.getGameProfile().getName());
        }
        var assistant = v.player(v.assistant);
        if (assistant != null) t.putString("Assistant", assistant.getGameProfile().getName());
        t.put("Original", v.original.save());
        t.putBoolean(
                "Existing",
                v.client == null
                        || StyleBook.get(v.level.getServer()).worn(v.client) != null);
        var other = v.player(v.edits(p.getUUID()) ? v.client : v.barber);
        t.putString("Other", other == null ? "" : other.getGameProfile().getName());
        BarberNet.send(p, t);
    }

    public static void mirror(ServerPlayer p) {
        if (visits.values().stream().anyMatch(v -> v.involves(p.getUUID()))) return;
        growWorn(p);
        var stored = StyleBook.get(p.server).worn(p.getUUID());
        BarberNet.send(p, view("mirror", MIRROR, p.getUUID(), stored));
    }

    static void interact(ServerPlayer b, BlockPos pos) {
        if (b.isSpectator() || !(b.level().getBlockEntity(pos) instanceof StationData station))
            return;
        var level = b.serverLevel();
        for (var v : List.copyOf(visits.values())) if (!v.valid()) end(v, "cancelled");
        var occupied = visits.values().stream().filter(v -> v.station == station).findFirst().orElse(null);
        if (occupied != null && b.isShiftKeyDown() && occupied.phase == Phase.WORK
                && occupied.client != null && occupied.assistant == null && occupied.nearby(b)
                && visits.values().stream().noneMatch(v -> v.involves(b.getUUID()))) {
            requestAssist(occupied, b);
            return;
        }
        if (occupied == null && b.isShiftKeyDown() && station.shakeCape()) {
            feedback(b, "cape_shaken");
            return;
        }
        if (visits.values().stream()
                .anyMatch(v -> v.station == station || v.involves(b.getUUID()))) {
            feedback(b, "busy");
            return;
        }
        ServerPlayer client = null;
        if (station.getBlockState().is(RealmBarber.CHAIR.get())) {
            var seats =
                    level.getEntitiesOfClass(
                            BarberSeat.class,
                            new AABB(pos),
                            s -> s.anchor().equals(pos) && s.isVehicle());
            if (seats.isEmpty()) {
                if (b.isPassenger()
                        || !level.getBlockState(pos.above())
                                .getCollisionShape(level, pos.above())
                                .isEmpty()) {
                    feedback(b, "seat_blocked");
                    return;
                }
                var seat = new BarberSeat(RealmBarber.SEAT.get(), level);
                seat.place(
                        pos,
                        station.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING));
                if (level.addFreshEntity(seat) && b.startRiding(seat, true)) {
                    b.setYRot(seat.getYRot());
                    feedback(b, "seated");
                } else seat.discard();
                return;
            }
            if (!(seats.getFirst().getFirstPassenger() instanceof ServerPlayer c) || c == b) return;
            if (visits.values().stream().anyMatch(v -> v.involves(c.getUUID()))) {
                feedback(b, "busy");
                return;
            }
            client = c;
        }
        if (client != null) growWorn(client);
        Visit v = new Visit(b, client, station);
        visits.put(v.id, v);
        if (client == null && b.isShiftKeyDown()) {
            v.phase = Phase.MODEL;
            show(v, b, "models");
        } else show(v, b, client == null ? "work" : "quote");
    }

    private static void requestAssist(Visit v, ServerPlayer requester) {
        if (v.pending != null) {
            feedback(requester, "assist_pending");
            return;
        }
        v.pending = requester.getUUID();
        v.pendingUntil = v.level.getGameTime() + 600;
        var lead = v.player(v.barber);
        lead.displayClientMessage(Component.translatable("barber.assist_notice",
                requester.getGameProfile().getName()), true);
        feedback(requester, "assist_requested");
        show(v, lead, "sync");
    }

    private static void reviewAssist(Visit v, ServerPlayer lead, BarberNet.Action action) {
        if (!lead.getUUID().equals(v.barber) || v.pending == null
                || !v.pending.toString().equals(action.note())) return;
        var candidate = v.player(v.pending);
        v.pending = null;
        if (action.value() == 1 && v.assistant == null && v.nearby(candidate)
                && visits.values().stream().noneMatch(visit -> visit.involves(candidate.getUUID()))) {
            if (v.price.wallet() && v.price.assistantShare() > 0 && !OriginsWallet.hasAccount(candidate)) {
                feedback(lead, "assist_wallet");
                feedback(candidate, "assist_wallet");
            } else {
                v.assistant = candidate.getUUID();
                show(v, candidate, "work");
                show(v, v.player(v.client), "watch");
            }
        } else feedback(candidate, "assist_closed");
        show(v, lead, "sync");
    }

    static void act(ServerPlayer p, BarberNet.Action a) {
        Visit v = visits.get(a.session());
        if (a.action().startsWith("lib_")) {
            libraryAction(p, a, v);
            return;
        }
        if (v == null || !v.involves(p.getUUID())) return;
        if (!v.valid()) {
            end(v, "cancelled");
            return;
        }
        UUID actor = p.getUUID();
        boolean barber = v.edits(actor);
        if (a.action().equals("cancel")) {
            end(v, "cancelled");
            return;
        }
        if (!barber) {
            if (a.action().equals("accept") && v.phase == Phase.INVITE) {
                v.request = a.note().strip();
                v.phase = Phase.WORK;
                v.touched = v.level.getGameTime();
                show(v, v.player(v.barber), "work");
                show(v, p, "watch");
            } else if (a.action().equals("approve") && v.phase == Phase.REVIEW) settle(v, p);
            return;
        }
        if (a.action().equals("model") && v.phase == Phase.MODEL && v.client == null) {
            net.minecraft.world.item.component.ResolvableProfile profile = null;
            if (!a.note().equals("steve")) {
                UUID id;
                try {
                    id = UUID.fromString(a.note());
                } catch (IllegalArgumentException bad) {
                    return;
                }
                var player = p.server.getPlayerList().getPlayer(id);
                if (player == null) {
                    feedback(p, "model_offline");
                    return;
                }
                profile =
                        new net.minecraft.world.item.component.ResolvableProfile(
                                player.getGameProfile());
            }
            v.station.chooseModel(profile);
            v.phase = Phase.WORK;
            v.touched = v.level.getGameTime();
            show(v, p, "work");
            return;
        }
        if (a.action().equals("quote") && v.phase == Phase.QUOTE && actor.equals(v.barber)) {
            boolean wallet = a.value() == 1;
            if (a.value() != 0 && !wallet || wallet && !v.walletAvailable) return;
            HaircutPrice offer;
            try {
                offer = HaircutPrice.parse(wallet, a.note());
            } catch (IllegalArgumentException invalid) {
                paymentError(v, p, wallet ? "barber.wallet_price_invalid" : "barber.price_limit");
                return;
            }
            if (wallet
                    && offer.amount() > 0
                    && (!OriginsWallet.hasAccount(p)
                            || !OriginsWallet.hasAccount(v.player(v.client)))) {
                paymentError(v, p, "error.cronicasrp.both_characters");
                return;
            }
            v.price = offer;
            v.phase = Phase.INVITE;
            v.touched = v.level.getGameTime();
            show(v, p, "wait");
            show(v, v.player(v.client), "invite");
            return;
        }
        if (v.phase != Phase.WORK) return;
        if (a.action().equals("assist")) {
            reviewAssist(v, p, a);
            return;
        }
        long now = v.level.getGameTime();
        v.touched = now;
        if (v.strokeTick != now) {
            v.strokeTick = now;
            v.edits.clear();
        }
        if (v.edits.merge(actor, 1 + a.cells().length, Integer::sum) > 128) {
            v.actorDirty.add(actor);
            return;
        }
        switch (a.action()) {
            case "begin" -> v.begin(actor);
            case "guard" -> ClipperGuard.fit(p, a.value());
            case "turn" -> {
                if (!actor.equals(v.barber) || a.value() < 0 || a.value() > 3) return;
                Direction facing = v.initialFacing;
                for (int i = 0; i < a.value(); i++) facing = facing.getClockWise();
                v.level.setBlock(
                        v.station.getBlockPos(),
                        v.station
                                .getBlockState()
                                .setValue(BlockStateProperties.HORIZONTAL_FACING, facing),
                        2);
                var client = v.player(v.client);
                if (client != null && client.getVehicle() instanceof BarberSeat seat) {
                    seat.setYRot(facing.toYRot());
                    client.setYBodyRot(facing.toYRot());
                    client.setYHeadRot(facing.toYRot());
                }
            }
            case "undo" -> {
                if (!v.undo.isEmpty()) {
                    v.draft = v.undo.pop();
                    v.lastEditor = null;
                    show(v, p, "sync");
                    v.watchDirty = true;
                }
            }
            case "texture" -> {
                if (a.value() >= 0
                        && a.value() < Hair.TEXTURE_COUNT
                        && v.draft.texture != a.value()
                        && Tools.has(p, "barber_comb")) {
                    v.begin(actor);
                    v.snapshot(actor);
                    v.draft.texture = a.value();
                    v.watchDirty = true;
                }
                show(v, p, "sync");
            }
            case "finish" -> {
                if (!actor.equals(v.barber)) return;
                if (v.client == null) {
                    v.station.finish(v.draft);
                    end(v, "saved");
                } else {
                    v.phase = Phase.REVIEW;
                    feedback(v.player(v.pending), "assist_closed");
                    v.pending = null;
                    show(v, v.player(v.client), "review");
                    show(v, p, "wait");
                    show(v, v.player(v.assistant), "wait");
                }
            }
            case "cut", "cut_mirror" -> {
                int index = a.value() >>> 8, setting = a.value() & 255;
                if (index >= Hair.Stroke.values().length) return;
                Hair.Stroke op = Hair.Stroke.values()[index];
                if (!Tools.allowed(p, op, setting)) {
                    show(v, p, "sync");
                    feedback(p, "tool_missing");
                    return;
                }
                if (a.cells().length == 0) return;
                v.snapshot(actor);
                Hair before = switch (op) {
                    case CLIP, BLEND, DETAIL, SHEAR, RAZOR, STENCIL -> v.draft.copy();
                    default -> null;
                };
                boolean mirrored = a.action().equals("cut_mirror");
                for (int cell : a.cells()) {
                    boolean changed = mirrored
                            ? v.draft.applyMirrored(op, cell, setting)
                            : v.draft.apply(op, cell, setting);
                    v.watchDirty |= changed;
                }
                if (before != null) v.station.cuttings(before.removedBy(v.draft), v.player(v.client));
            }
        }
    }

    private static void libraryAction(ServerPlayer player, BarberNet.Action action, Visit visit) {
        UUID id = player.getUUID();
        if (player.isSpectator() || !player.isAlive()) return;
        if (visit != null) {
            if (!visit.edits(id) || visit.phase != Phase.WORK || !visit.valid()) return;
        } else if (!MIRROR.equals(action.session())
                || visits.values().stream().anyMatch(v -> v.involves(id))) return;
        int now = player.server.getTickCount();
        if (Objects.equals(libraryTicks.put(id, now), now)) return;
        if (visit != null) visit.touched = visit.level.getGameTime();

        var book = StyleBook.get(player.server);
        var library = book.library;
        if (visit == null) growWorn(player);
        Hair current = visit == null ? book.worn(id) : visit.draft;
        String notice = "";
        CutLibrary.Cut selected = null, lookup = null;
        switch (action.action()) {
            case "lib_open" -> {}
            case "lib_save" -> {
                String name = action.note().strip();
                if (current == null) notice = "no_cut";
                else if (!CutLibrary.validName(name)) notice = "name_invalid";
                else if (library.full(id)) notice = "full";
                else {
                    selected = library.save(id, name, current);
                    book.setDirty();
                    notice = "saved_notice";
                }
            }
            case "lib_lookup" -> {
                lookup = library.resolve(id, action.note());
                if (lookup == null) notice = "unknown";
            }
            case "lib_import" -> {
                lookup = library.resolve(id, action.note());
                if (lookup == null) notice = "unknown";
                else if (library.contains(id, lookup)) notice = "already_saved";
                else if (library.full(id)) notice = "full";
                else {
                    if (lookup.key().isEmpty()) lookup = library.save(id, lookup.name(), lookup.hair());
                    else library.collect(id, lookup);
                    book.setDirty();
                    notice = "imported";
                }
            }
            case "lib_remove" -> {
                var cut = library.find(action.note());
                if (cut != null && library.remove(id, cut)) {
                    book.setDirty();
                    notice = "removed";
                }
            }
            case "lib_apply" -> {
                var cut = action.value() == 0 ? library.resolve(id, action.note()) : null;
                Hair replacement = action.value() == 1
                        ? HairPreset.find(action.note()) : cut == null ? null : cut.hair();
                if (replacement == null) notice = "unknown";
                else if (visit == null) {
                    book.equip(id, replacement, player.server.overworld().getDayTime());
                    publish(player);
                    current = replacement;
                    notice = "equipped";
                } else {
                    visit.begin(id);
                    visit.snapshot(id);
                    visit.draft = replacement;
                    visit.watchDirty = true;
                    show(visit, player, "sync");
                    current = replacement;
                    notice = "applied";
                }
            }
            default -> { return; }
        }

        var tag = view("library", action.session(), visit == null ? id : visit.client, current);
        var entries = new net.minecraft.nbt.ListTag();
        library.list(id).forEach(cut -> entries.add(cut.tag()));
        tag.put("Cuts", entries);
        if (selected != null) tag.putString("Selected", selected.key());
        if (lookup != null) {
            tag.put("Lookup", lookup.tag());
            tag.putString("LookupInput", action.note().strip());
        }
        tag.putString("Notice", notice);
        BarberNet.send(player, tag);
    }

    private static void settle(Visit v, ServerPlayer client) {
        ServerPlayer b = v.player(v.barber);
        if (b == null) return;
        ServerPlayer assistant = v.player(v.assistant);
        long assistantPay = assistant == null ? 0 : v.price.assistantShare();
        if (v.price.amount() > 0) {
            String error =
                    v.price.wallet()
                            ? OriginsWallet.pay(client, b, assistant, v.price.amount(), assistantPay)
                            : payEmeralds(client, b, assistant, (int) v.price.amount(), (int) assistantPay);
            if (!error.isEmpty()) {
                paymentError(v, client, error);
                return;
            }
        }
        var book = StyleBook.get(client.server);
        book.equip(client.getUUID(), v.draft, client.server.overworld().getDayTime());
        end(v, "saved");
        publish(client);
        if (v.price.wallet() && v.price.amount() > 0) {
            OriginsWallet.sync(client);
            OriginsWallet.sync(b);
            if (assistantPay > 0) OriginsWallet.sync(assistant);
        }
    }

    private static void paymentError(Visit v, ServerPlayer player, String reason) {
        var notice = view("payment_error", v.id, null, null);
        notice.putString("Error", reason);
        BarberNet.send(player, notice);
    }

    private static String payEmeralds(ServerPlayer client, ServerPlayer barber, ServerPlayer assistant,
                                      int price, int assistantPay) {
        var inventory = client.getInventory();
        int funds =
                inventory.items.stream()
                        .filter(s -> s.is(Items.EMERALD))
                        .mapToInt(ItemStack::getCount)
                        .sum();
        if (funds < price) {
            return "barber.funds";
        }
        int due = price;
        for (var stack : inventory.items) {
            if (due == 0) break;
            if (stack.is(Items.EMERALD)) {
                int n = Math.min(due, stack.getCount());
                stack.shrink(n);
                due -= n;
            }
        }
        inventory.setChanged();
        giveEmeralds(barber, price - assistantPay);
        if (assistantPay > 0) giveEmeralds(assistant, assistantPay);
        return "";
    }

    private static void giveEmeralds(ServerPlayer barber, int amount) {
        var pay = new ItemStack(Items.EMERALD, amount);
        barber.addItem(pay);
        if (!pay.isEmpty()) barber.drop(pay, false);
    }

    private static void end(Visit v, String why) {
        visits.remove(v.id);
        v.station.flushCuttings();
        feedback(v.player(v.pending), "assist_closed");
        for (var p : new ServerPlayer[] {v.player(v.barber), v.player(v.client), v.player(v.assistant)})
            if (p != null) {
                var t = view("close", v.id, null, null);
                BarberNet.send(p, t);
                feedback(p, why);
            }
    }

    private static void syncStyle(ServerPlayer to, ServerPlayer subject) {
        var hair = StyleBook.get(subject.server).worn(subject.getUUID());
        if (hair != null) BarberNet.send(to, view("style", MIRROR, subject.getUUID(), hair));
    }

    private static void publish(ServerPlayer subject) {
        syncStyle(subject, subject);
        for (var p :
                subject.serverLevel()
                        .getChunkSource()
                        .chunkMap
                        .getPlayers(subject.chunkPosition(), false))
            if (p != subject) syncStyle(p, subject);
    }

    @SubscribeEvent
    public static void chooseDummy(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !e.getEntity().isShiftKeyDown()) return;
        var state = e.getLevel().getBlockState(e.getPos());
        if (!state.is(RealmBarber.HEAD.get())
                && !(state.is(RealmBarber.CHAIR.get()) && e.getItemStack().isEmpty())) return;
        if (e.getItemStack().is(RealmBarber.TOOLS.get("barber_broom").get())) return;
        if (e.getEntity() instanceof ServerPlayer p) interact(p, e.getPos());
        e.setCancellationResult(
                net.minecraft.world.InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void seatedClient(
            net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract e) {
        if (e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND
                || !(e.getTarget() instanceof net.minecraft.world.entity.player.Player subject)
                || !(subject.getVehicle() instanceof BarberSeat seat)) return;
        if (e.getEntity() instanceof ServerPlayer barber) interact(barber, seat.anchor());
        e.setCancellationResult(
                net.minecraft.world.InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void track(PlayerEvent.StartTracking e) {
        if (e.getEntity() instanceof ServerPlayer viewer
                && e.getTarget() instanceof ServerPlayer subject) syncStyle(viewer, subject);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !growWorn(p)) syncStyle(p, p);
    }

    @SubscribeEvent
    public static void returnToWorld(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) publish(p);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        libraryTicks.remove(e.getEntity().getUUID());
        for (var v : List.copyOf(visits.values()))
            if (v.involves(e.getEntity().getUUID())) end(v, "cancelled");
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        var server = e.getServer();
        int tick = server.getTickCount();
        if (tick % 4 != 0) return;
        for (var v : List.copyOf(visits.values())) {
            if (!v.valid()
                    || v.level.getGameTime() - v.touched > (v.phase == Phase.WORK ? 12000 : 2400))
                end(v, "cancelled");
            else if (v.phase == Phase.WORK) {
                v.station.flushCuttings();
                if (v.watchDirty) {
                    v.watchDirty = false;
                    show(v, v.player(v.client), "sync");
                    if (v.assistant != null) {
                        v.actorDirty.add(v.barber);
                        v.actorDirty.add(v.assistant);
                    }
                }
                if (v.pending != null
                        && (v.level.getGameTime() >= v.pendingUntil || !v.nearby(v.player(v.pending)))) {
                    feedback(v.player(v.pending), "assist_closed");
                    v.pending = null;
                    v.actorDirty.add(v.barber);
                }
                for (UUID actor : v.actorDirty) show(v, v.player(actor), "sync");
                v.actorDirty.clear();
            }
        }
        if (tick % 20 == 0) server.getPlayerList().getPlayers().forEach(Services::growWorn);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent e) {
        visits.clear();
        libraryTicks.clear();
    }
}
