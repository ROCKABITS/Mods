package pt.realmbarber.client;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import pt.realmbarber.*;

import java.util.*;

/**
 * A barber stays in the world. The inverse of the rendered head pose maps the crosshair to the
 * scalp.
 */
@EventBusSubscriber(modid = RealmBarber.ID, value = Dist.CLIENT)
public final class WorldCut {
    static WorldCut active;
    private static final Minecraft mc = Minecraft.getInstance();
    final UUID token, subject;
    final boolean lead;
    final BlockPos station;
    final String request;
    UUID pendingAssistant;
    String pendingName;
    boolean team;
    Hair hair;
    int guard, colour = 15, lifted = -1, liftRadius;
    private final Map<String, Integer> sizes = new HashMap<>();

    int radius() {
        return sizes.getOrDefault(
                tool(),
                switch (tool()) {
                    case "tint_brush", "folding_razor", "hair_clipper" -> 1;
                    default -> 0;
                });
    }

    void setRadius(int value) {
        stop();
        sizes.put(tool(), Math.clamp(value, 0, 2));
    }

    HairSurface surface() {
        int opposite = mirrored && lifted >= 0 ? Hair.mirrorCell(lifted) : -1;
        if (opposite >= 0 && hair.length(opposite) == 0) opposite = -1;
        return HairSurface.of(hair, lifted, opposite, liftRadius);
    }

    private final CutAudio audio = new CutAudio();
    private int previous = -1, growTick;
    private boolean ending;
    boolean drawing, alternate, mirrored;
    Hair.Form combStyle;
    int combThickness = 2;
    private boolean pressing, showHelp;
    String studioTool;
    private String lastTool = "";
    private final BitSet touched = new BitSet();
    private final Matrix4f inverse = new Matrix4f();
    private Vec3 cameraAtPose;
    private HairSurface.Fall fall;
    private HairMotion.Sway sway = HairMotion.Sway.STILL;
    private long poseTime;
    private static long lastZoomFrame;
    private static double zoomAmount;
    static final KeyMapping FINISH = key("finish", GLFW.GLFW_KEY_ENTER),
            CANCEL = key("cancel", GLFW.GLFW_KEY_BACKSPACE),
            MODE = key("mode", GLFW.GLFW_KEY_V),
            TEXTURE = key("texture", GLFW.GLFW_KEY_T),
            HELP = key("help", GLFW.GLFW_KEY_H),
            STUDIO = key("studio", GLFW.GLFW_KEY_G),
            SIZE = key("size", GLFW.GLFW_KEY_B),
            MIRROR = key("mirror", GLFW.GLFW_KEY_M);

    private static final List<KeyMapping> KEYS =
            List.of(FINISH, CANCEL, MODE, TEXTURE, HELP, STUDIO, SIZE, MIRROR);

    private static KeyMapping key(String id, int code) {
        return new KeyMapping(
                "key.realmbarber." + id,
                KeyConflictContext.IN_GAME,
                com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,
                code,
                "key.categories.realmbarber");
    }

    static void keys(RegisterKeyMappingsEvent e) {
        for (var k : KEYS) e.register(k);
    }

    WorldCut(CompoundTag d) {
        // Do not interpret the click that opened the station, or keys pressed before the visit.
        pressing = mc.options.keyUse.isDown();
        for (var key : KEYS) {
            while (key.consumeClick()) {
                /* discard pending input from outside this visit */
            }
        }
        token = d.getUUID("Session");
        subject = d.hasUUID("Subject") ? d.getUUID("Subject") : null;
        station = BlockPos.of(d.getLong("Station"));
        lead = d.getBoolean("Lead");
        sync(d);
        request = d.getString("Request");
        guard = Tools.fitted(Tools.clipper(mc.player));
        if (!request.isBlank()) mc.player.displayClientMessage(Component.literal(request), true);
    }

    void sync(CompoundTag data) {
        hair = Hair.load(data.getCompound("Hair"));
        pendingAssistant = data.hasUUID("Pending") ? data.getUUID("Pending") : null;
        pendingName = data.getString("PendingName");
        team = data.getBoolean("Team");
    }

    void answerAssistant(UUID pending, boolean accept) {
        BarberNet.send(token, "assist", accept ? 1 : 0, new int[0], pending.toString());
    }

    void capture(PoseStack p, HairSurface.Fall fall, HairMotion.Sway sway) {
        this.fall = fall;
        this.sway = sway;
        p.last().pose().invert(inverse);
        cameraAtPose = mc.gameRenderer.getMainCamera().getPosition();
        poseTime = System.nanoTime();
    }

    HairSurface.Hit target() {
        if (cameraAtPose == null
                || System.nanoTime() - poseTime > 500_000_000L
                || mc.player == null
                || mc.level == null) return null;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition(),
                dir =
                        Vec3.directionFromRotation(
                                mc.gameRenderer.getMainCamera().getXRot(),
                                mc.gameRenderer.getMainCamera().getYRot());
        Vec3 relative = eye.subtract(cameraAtPose);
        var origin = inverse.transformPosition(relative.toVector3f());
        var ray = inverse.transformDirection(dir.toVector3f());
        double scale = ray.length();
        if (scale == 0) return null;
        var hit = surface().pick(new Vec3(origin), new Vec3(ray.normalize()), fall, sway);
        if (hit == null || hit.distance() / scale > mc.player.blockInteractionRange()) return null;
        var end = eye.add(dir.scale(hit.distance() / scale));
        var wall =
                mc.level.clip(
                        new ClipContext(
                                eye,
                                end,
                                ClipContext.Block.COLLIDER,
                                ClipContext.Fluid.NONE,
                                mc.player));
        if (wall.getType() != HitResult.Type.MISS
                && !wall.getBlockPos().equals(station)
                && eye.distanceToSqr(wall.getLocation()) + .002 < eye.distanceToSqr(end))
            return null;
        return hit;
    }

    String tool() {
        if (studioTool == null) return Tools.held(mc.player.getMainHandItem());
        return !studioTool.isEmpty() && Tools.has(mc.player, studioTool) ? studioTool : "";
    }

    private Hair.Stroke operation(String tool) {
        return switch (tool) {
            case "hair_clipper" -> alternate ? Hair.Stroke.BLEND : Hair.Stroke.CLIP;
            case "detail_trimmer" -> alternate ? Hair.Stroke.STENCIL : Hair.Stroke.DETAIL;
            case "barber_shears" -> Hair.Stroke.SHEAR;
            case "folding_razor" -> Hair.Stroke.RAZOR;
            case "tint_brush" -> alternate ? Hair.Stroke.TIPS : Hair.Stroke.DYE;
            case "growth_tonic" -> Hair.Stroke.GROW;
            case "barber_comb" -> combStyle == null ? null : Hair.Stroke.STYLE;
            default -> null;
        };
    }

    void command(String name, int val) {
        if (name.equals("finish") || name.equals("cancel")) {
            ending = true;
            audio.select("");
        }
        BarberNet.send(token, name, val, new int[0], "");
    }

    private void lift(HairSurface.Hit hit) {
        if (hit == null || hair.length(hit.cell()) == 0) return;
        lifted = hit.cell();
        liftRadius = tool().equals("barber_comb") ? radius() : sizes.getOrDefault("barber_comb", 0);
        mc.player.playSound(SoundEvents.WOOL_HIT, .27f, 1.35f);
    }

    private void change(int step) {
        String tool = tool();
        switch (tool) {
            case "tint_brush" -> colour = 1 + Math.floorMod(colour - 1 + step, 16);
            case "detail_trimmer" -> setRadius(Math.floorMod(radius() + step, 3));
            case "hair_clipper" -> {
                int old = guard;
                for (int i = 0; i < 4; i++) {
                    guard = Math.floorMod(guard + step, 4);
                    if (Tools.allowed(mc.player, Hair.Stroke.CLIP, guard)) break;
                }
                if (old == guard && guard == 0)
                    mc.player.displayClientMessage(tr("need_guard"), true);
                else command("guard", guard);
            }
            default -> {
                if (tool.startsWith("clipper_guard_")) {
                    guard = tool.charAt(tool.length() - 1) - '0';
                    command("guard", guard);
                    var inv = mc.player.getInventory();
                    for (int i = 0; i < 9; i++)
                        if (Tools.held(inv.getItem(i)).equals("hair_clipper")) {
                            inv.selected = i;
                            break;
                        }
                } else if (tool.equals("barber_comb")
                        || tool.equals("barber_shears") && Tools.has(mc.player, "barber_comb"))
                    lift(target());
            }
        }
    }

    void begin() {
        drawing = true;
        previous = -1;
        touched.clear();
        growTick = 0;
        command("begin", 0);
    }

    void stop() {
        drawing = false;
        previous = -1;
        touched.clear();
    }

    void toggleMirror() {
        stop();
        mirrored = !mirrored;
    }

    void selectCombStyle(Hair.Form form) {
        stop();
        lifted = -1;
        combStyle = form;
    }

    void cycleCombStyle() {
        var forms = Hair.Form.values();
        selectCombStyle(combStyle == null ? forms[0]
                : combStyle.ordinal() + 1 == forms.length ? null : forms[combStyle.ordinal() + 1]);
    }

    Component combStyleLabel(Hair.Form form) {
        return tr(form == null ? "form.comb" : "form." + form.name().toLowerCase(Locale.ROOT));
    }

    Component tonicModeLabel() {
        return tr(alternate ? "mode.grow_volume" : "mode.grow");
    }

    void cycleTexture() {
        command("texture", (hair.texture + 1) % Hair.TEXTURE_COUNT);
    }

    Component mirrorLabel() {
        return tr(mirrored ? "mirror.on" : "mirror.off");
    }

    void pass(HairSurface.Hit hit) {
        if (ending) return;
        if (hit == null) {
            previous = -1;
            return;
        }
        String tool = tool();
        if (tool.equals("barber_comb") && combStyle == null) {
            if (lifted != hit.cell() || liftRadius != radius()) lift(hit);
            return;
        }
        Hair.Stroke op = operation(tool);
        if (op == null) return;
        if (op == Hair.Stroke.GROW) {
            if (growTick > 0) {
                growTick--;
                return;
            }
            growTick = 3;
            touched.clear();
        }
        int fine = hit.fine(),
                cell = hit.cell(),
                setting =
                        switch (op) {
                            case CLIP -> guard;
                            case DYE, TIPS -> colour;
                            case DETAIL, STENCIL -> radius() + 1;
                            case SHEAR -> hit.hanging() ? Hair.TRIM_ONE : Hair.TRIM_SURFACE;
                            case STYLE -> combStyle.value(combThickness);
                            case GROW -> alternate ? Hair.GROW_VOLUME : 0;
                            default -> 0;
                        };
        if (!Tools.allowed(mc.player, op, setting)) return;
        var batch = new ArrayList<Integer>();
        if (op == Hair.Stroke.SHEAR && lifted >= 0) {
            int centre = Hair.within(lifted, cell, liftRadius) ? cell : lifted;
            Hair.forEachLock(centre, radius(), i -> apply(op, i, setting, batch));
            lifted = -1;
        } else {
            int prev = previous >= 0 && previous / 1024 == fine / 1024 ? previous : fine;
            int px = prev % 32, py = prev / 32 % 32, x = fine % 32, y = fine / 32 % 32;
            int steps = Math.max(1, Math.max(Math.abs(x - px), Math.abs(y - py)));
            for (int n = 1; n <= steps; n++) {
                int xx = px + Math.round((x - px) * n / (float) steps),
                        yy = py + Math.round((y - py) * n / (float) steps);
                if (op == Hair.Stroke.DETAIL)
                    apply(op, Hair.detailId(fine / 1024, xx, yy), setting, batch);
                else {
                    int centre = Hair.id(fine / 1024, xx / 4, yy / 4);
                    if (op == Hair.Stroke.STENCIL) apply(op, centre, setting, batch);
                    else Hair.forEachLock(centre, radius(), i -> apply(op, i, setting, batch));
                }
            }
        }
        previous = fine;
        for (int k = 0; k < batch.size(); k += 32) {
            int[] ids =
                    batch.subList(k, Math.min(batch.size(), k + 32)).stream()
                            .mapToInt(Integer::intValue)
                            .toArray();
            BarberNet.send(token, mirrored ? "cut_mirror" : "cut", op.ordinal() << 8 | setting,
                    ids, "");
        }
        if (!batch.isEmpty()) audio.contact(mc.player, op);
    }

    static void clear() {
        if (active != null) active.audio.select("");
        active = null;
    }

    private void apply(Hair.Stroke op, int cell, int setting, List<Integer> batch) {
        // A wide stroke or drag across the centre can encounter the same pair from each side.
        int contact = mirrored ? Math.min(cell, Hair.mirrorTarget(op, cell)) : cell;
        if (touched.get(contact)) return;
        touched.set(contact);
        boolean changed = mirrored
                ? hair.applyMirrored(op, contact, setting)
                : hair.apply(op, contact, setting);
        if (changed) batch.add(contact);
    }

    private static boolean playing() {
        return active != null && !active.ending && mc.screen == null && mc.player != null;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (active != null) {
            boolean toolActive = !active.ending && mc.player != null
                    && (mc.screen == null || mc.screen instanceof CutScreen);
            active.audio.select(toolActive ? active.tool() : "");
        }
        if (!playing()) {
            if (active != null && !(mc.screen instanceof CutScreen)) {
                active.stop();
                active.pressing = false;
            }
            return;
        }
        var s = active;
        if (STUDIO.consumeClick()) {
            s.stop();
            mc.setScreen(new CutScreen(s));
            return;
        }
        String tool = s.tool();
        if (!tool.equals(s.lastTool)) {
            s.stop();
            s.alternate = false;
            s.lastTool = tool;
        }
        if (FINISH.consumeClick() && s.lead) {
            s.command("finish", 0);
            s.stop();
            return;
        }
        if (CANCEL.consumeClick()) {
            s.command("cancel", 0);
            s.stop();
            return;
        }
        if (MODE.consumeClick()) {
            if (tool.equals("barber_comb")) s.cycleCombStyle();
            else {
                s.alternate = !s.alternate;
                s.stop();
            }
        }
        if (MIRROR.consumeClick()) s.toggleMirror();
        if (TEXTURE.consumeClick() && Tools.has(mc.player, "barber_comb"))
            s.cycleTexture();
        if (SIZE.consumeClick() && (s.operation(tool) != null || tool.equals("barber_comb")))
            s.setRadius((s.radius() + 1) % 3);
        if (HELP.consumeClick()) s.showHelp = !s.showHelp;
        if (!mc.options.keyUse.isDown()) s.pressing = false;
        if (mc.options.keyAttack.isDown()) {
            if (!s.drawing) s.begin();
            s.pass(s.target());
        } else s.stop();
    }

    @SubscribeEvent
    public static void click(InputEvent.InteractionKeyMappingTriggered e) {
        if (!playing() || e.isPickBlock()) return;
        e.setCanceled(true);
        e.setSwingHand(false);
        var s = active;
        if (e.isUseItem() && !s.pressing) {
            s.pressing = true;
            s.change(1);
        }
        if (e.isAttack() && !s.drawing) {
            s.begin();
            s.pass(s.target());
        }
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (playing() && Screen.hasShiftDown()) {
            e.setCanceled(true);
            if (e.getScrollDeltaY() != 0) active.change(e.getScrollDeltaY() > 0 ? 1 : -1);
        }
    }

    @SubscribeEvent
    public static void undo(InputEvent.Key e) {
        if (playing()
                && e.getKey() == GLFW.GLFW_KEY_Z
                && e.getAction() == GLFW.GLFW_PRESS
                && Screen.hasControlDown()) {
            active.stop();
            active.lifted = -1;
            active.command("undo", 0);
        }
    }

    @SubscribeEvent
    public static void zoom(ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov()) return;
        long now = System.nanoTime();
        double elapsed = Math.min(.12, (now - lastZoomFrame) * 1e-9);
        lastZoomFrame = now;
        double target = playing() && mc.options.getCameraType().isFirstPerson() ? 1 : 0;
        zoomAmount += (target - zoomAmount) * (1 - Math.exp(-elapsed * 15));
        if (zoomAmount > .001) e.setFOV(e.getFOV() * (1 - .18 * zoomAmount));
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("barber." + key, args);
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post e) {
        if (!playing() || mc.options.hideGui) return;
        WorldCut s = active;
        var g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        String tool = s.tool();
        Component setting =
                switch (tool) {
                    case "hair_clipper" -> tr(s.alternate ? "mode.blend" : "guard_set", s.guard);
                    case "detail_trimmer" ->
                            tr(s.alternate ? "mode.stencil" : "width", 2 * s.radius() + 1);
                    case "tint_brush" ->
                            tr(
                                    s.alternate ? "tips_colour" : "base_colour",
                                    Component.translatable(
                                            "color.minecraft."
                                                    + DyeColor.byId(s.colour - 1).getName()));
                    case "barber_comb" -> tr("comb_mode", MODE.getTranslatedKeyMessage(),
                            s.combStyleLabel(s.combStyle));
                    case "barber_shears" ->
                            tr(s.lifted >= 0 ? "lock_ready" : "comb_touch");
                    case "growth_tonic" -> tr("tonic_mode", MODE.getTranslatedKeyMessage(),
                            s.tonicModeLabel());
                    case "folding_razor" -> tr("shave_area");
                    default -> tr(tool.startsWith("clipper_guard_") ? "fit_guard" : "equip");
                };
        int y = h - 86;
        if (s.operation(tool) != null || tool.equals("barber_comb"))
            setting =
                    setting.copy()
                            .append(" · ")
                            .append(
                                    tr(
                                            "tool_size",
                                            SIZE.getTranslatedKeyMessage(),
                                            2 * s.radius() + 1));
        g.drawCenteredString(mc.font, setting, w / 2, y, 0xfff3ede2);
        if (tool.equals("tint_brush")) {
            for (int i = 1; i <= 16; i++) {
                int x = w / 2 - 56 + (i - 1) * 7;
                if (i == s.colour) g.fill(x - 1, y - 11, x + 7, y - 3, 0xffffffff);
                g.fill(x, y - 10, x + 6, y - 4, 0xff000000 | Hair.COLOURS[i]);
            }
        }
        Component keys = s.lead ? tr("work_keys", FINISH.getTranslatedKeyMessage(),
                STUDIO.getTranslatedKeyMessage())
                : tr("assist_work_keys", STUDIO.getTranslatedKeyMessage());
        g.drawCenteredString(mc.font, keys, w / 2, 8, 0xfff3ede2);
        Component mirror = tr("mirror.control", MIRROR.getTranslatedKeyMessage(), s.mirrorLabel());
        g.drawCenteredString(mc.font, mirror, w / 2, 21, s.mirrored ? 0xffa8cec1 : 0xffe1dcce);
        if (s.showHelp) {
            int yy = 34;
            for (var line :
                    mc.font.split(
                            tr(
                                    "world_help",
                                    CANCEL.getTranslatedKeyMessage(),
                                    MODE.getTranslatedKeyMessage(),
                                    TEXTURE.getTranslatedKeyMessage()),
                            Math.min(290, w - 24))) {
                g.fill(7, yy - 1, Math.min(307, w - 7), yy + 10, 0xc5202426);
                g.drawString(mc.font, line, 10, yy, 0xfff4ece2);
                yy += 11;
            }
        } else if (tool.equals("tint_brush")
                || tool.equals("hair_clipper")
                || tool.equals("detail_trimmer")) {
            g.drawCenteredString(
                    mc.font,
                    tr("adjust", mc.options.keyUse.getTranslatedKeyMessage()),
                    w / 2,
                    34,
                    0xffe1dcce);
        }
    }
}
