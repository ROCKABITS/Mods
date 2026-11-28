package pt.realmbarber.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;

import org.lwjgl.glfw.GLFW;

import pt.realmbarber.*;

import java.util.*;

public final class BarberScreen extends Screen {
    public final UUID token;
    private UUID subject;
    private String mode, other = "", request = "";
    private Hair hair, original;
    private boolean hasHair, existing, guide, help, before, orbit, combing, dragging;
    private HaircutPrice price;
    private boolean walletAvailable, useWallet;
    private int tool, guard, colour = 1, lifted = -1, turn;
    private double lift, startY, lastX, lastY;

    private record Clipping(double x, double y, double drift, int colour, long time) {}

    private final Deque<Clipping> clippings = new ArrayDeque<>();
    private long snip, lastBuzz;
    private boolean alternate;
    private final HeadView camera = new HeadView();
    private final BitSet touched = new BitSet(Hair.COUNT);
    private EditBox note;
    private static final Hair.Stroke[] MAIN = {
        Hair.Stroke.CLIP,
        Hair.Stroke.SHEAR,
        Hair.Stroke.DETAIL,
        Hair.Stroke.RAZOR,
        Hair.Stroke.DYE,
        Hair.Stroke.GROW
    };

    BarberScreen(CompoundTag d) {
        super(tr("title"));
        token = d.getUUID("Session");
        assign(d);
        var player = Minecraft.getInstance().player;
        if (player != null) {
            for (int i = 0; i < MAIN.length; i++)
                if (player.getMainHandItem().is(RealmBarber.TOOLS.get(Tools.item(MAIN[i])).get()))
                    tool = i;
            if (!Tools.has(player, Tools.item(MAIN[tool])))
                for (int i = 0; i < MAIN.length; i++)
                    if (Tools.has(player, Tools.item(MAIN[i]))) {
                        tool = i;
                        break;
                    }
            for (int i = 1; i <= 16; i++)
                if (Tools.allowed(player, Hair.Stroke.DYE, i)) {
                    colour = i;
                    break;
                }
        }
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("barber." + key, args);
    }

    private void assign(CompoundTag d) {
        mode = d.getString("Mode");
        subject = d.hasUUID("Subject") ? d.getUUID("Subject") : null;
        hasHair = d.contains("Hair");
        hair = Hair.load(d.getCompound("Hair"));
        original = Hair.load(d.getCompound("Original"));
        existing = d.getBoolean("Existing");
        other = d.getString("Other");
        walletAvailable = d.getBoolean("WalletAvailable");
        useWallet = d.getBoolean("Wallet");
        price = new HaircutPrice(useWallet, d.getLong("Price"));
        note = null;
        request = d.getString("Request");
    }

    void update(CompoundTag d) {
        String change = d.getString("Mode");
        if (change.equals("sync")) {
            hair = Hair.load(d.getCompound("Hair"));
            return;
        }
        if (change.equals("payment_error")) {
            error = Component.translatable(d.getString("Error"));
            return;
        }
        assign(d);
        resetGesture();
        error = Component.empty();
        rebuildWidgets();
    }

    private Component error = Component.empty();

    private boolean work() {
        return mode.equals("work");
    }

    private boolean booking() {
        return mode.equals("invite") || mode.equals("quote");
    }

    private void send(String action, int value) {
        BarberNet.send(token, action, value, new int[0], "");
    }

    @Override
    public void onClose() {
        if (!mode.equals("mirror")) send("cancel", 0);
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float tick) {
        // The shop is already behind our first-person view. Screen.render calls this after the tool
        // meshes.
    }

    @Override
    protected void init() {
        String previousInput = note == null ? null : note.getValue();
        note = null;
        int w = Math.min(102, width / 3);
        if (mode.equals("quote") || mode.equals("invite")) {
            int y = height - 49;
            boolean quote = mode.equals("quote");
            boolean chooseCurrency = quote && walletAvailable;
            int x = width / 2 - 90;
            note = new EditBox(font, x, y, chooseCurrency ? 75 : 180, 18, quoteLabel());
            note.setMaxLength(quote ? 19 : 96);
            if (quote) {
                note.setFilter(
                        value ->
                                useWallet
                                        ? value.matches("[0-9]{0,16}([.,][0-9]{0,2})?")
                                        : value.matches("[0-9]{0,2}"));
                note.setValue(previousInput == null ? "0" : previousInput);
                if (chooseCurrency) {
                    addRenderableWidget(
                            Button.builder(
                                            tr(useWallet ? "wallet" : "emeralds"),
                                            button -> {
                                                useWallet = !useWallet;
                                                note.setValue("0");
                                                error = Component.empty();
                                                rebuildWidgets();
                                            })
                                    .bounds(x + 79, y, 101, 18)
                                    .tooltip(Tooltip.create(tr("switch_currency")))
                                    .build());
                }
            } else {
                note.setHint(tr("brief_hint"));
                if (previousInput != null) note.setValue(previousInput);
            }
            addRenderableWidget(note);
            setInitialFocus(note);
        }
        String primary =
                switch (mode) {
                    case "quote" -> "offer";
                    case "invite" -> "sit_accept";
                    case "work" -> "finish";
                    case "review" -> "approve";
                    case "mirror" -> "done";
                    default -> "";
                };
        if (!primary.isEmpty())
            addRenderableWidget(
                    Button.builder(tr(primary), b -> primary())
                            .bounds(width - w - 6, height - 22, w, 17)
                            .build());
        if (!mode.equals("mirror"))
            addRenderableWidget(
                    Button.builder(tr("cancel"), b -> onClose())
                            .bounds(6, height - 22, Math.min(72, w), 17)
                            .build());
        if (work())
            addRenderableWidget(
                    Button.builder(tr("undo"), b -> send("undo", 0)).bounds(6, 7, 55, 16).build());
    }

    private Component quoteLabel() {
        if (!mode.equals("quote")) return tr("brief");
        return tr(useWallet ? "asking_wallet" : "asking");
    }

    private void primary() {
        switch (mode) {
            case "quote" -> {
                String input = note.getValue();
                try {
                    HaircutPrice.parse(useWallet, input);
                } catch (IllegalArgumentException invalid) {
                    error = tr(useWallet ? "wallet_price_invalid" : "price_limit");
                    return;
                }
                BarberNet.send(token, "quote", useWallet ? 1 : 0, new int[0], input);
            }
            case "invite" -> BarberNet.send(token, "accept", 0, new int[0], note.getValue());
            case "work" -> send("finish", 0);
            case "review" -> send("approve", 0);
            case "mirror" -> onClose();
        }
    }

    private Hair.Stroke stroke() {
        if (alternate)
            return switch (MAIN[tool]) {
                case CLIP -> Hair.Stroke.BLEND;
                case DYE -> Hair.Stroke.TIPS;
                case DETAIL -> Hair.Stroke.STENCIL;
                default -> MAIN[tool];
            };
        return MAIN[tool];
    }

    private int setting() {
        return switch (stroke()) {
            case CLIP -> guard;
            case DYE, TIPS -> colour;
            default -> 0;
        };
    }

    private void switchTool(int next) {
        if (next < 0 || next >= MAIN.length) return;
        if (tool == next) alternate = !alternate;
        else {
            tool = next;
            alternate = false;
        }
        resetGesture();
    }

    private void rotate(double delta) {
        camera.yaw += delta;
        int next = Math.floorMod((int) Math.round(camera.yaw / 90), 4);
        if (work() && next != turn) {
            turn = next;
            send("turn", next);
        }
    }

    private void changeSetting(int dir) {
        var p = minecraft.player;
        if (stroke() == Hair.Stroke.CLIP) {
            for (int i = 0; i < 4; i++) {
                guard = Math.floorMod(guard + dir, 4);
                if (Tools.allowed(p, stroke(), guard)) break;
            }
        } else if (stroke() == Hair.Stroke.DYE || stroke() == Hair.Stroke.TIPS) {
            for (int i = 0; i < 16; i++) {
                colour = 1 + Math.floorMod(colour - 1 + dir, 16);
                if (Tools.allowed(p, stroke(), colour)) break;
            }
        }
    }

    private void resetGesture() {
        orbit = combing = dragging = false;
        lifted = -1;
        lift = 0;
        touched.clear();
    }

    private boolean overHead(double y) {
        return y > 25 && y < height - (work() ? 65 : 52);
    }

    private int trayLeft() {
        return width / 2 - MAIN.length * 11;
    }

    private void camera() {
        camera.cx = width * .5;
        camera.cy = height * (work() ? .455 : .47);
        camera.scale = Math.max(5, Math.min(width / 19.0, (height - (work() ? 82 : 72)) / 13.0));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        camera();
        g.fill(0, 0, width, height, 0x88525a56);
        var skin = Mesh.DUMMY;
        boolean outer = false;
        if (subject != null) {
            var entity = minecraft.level == null ? null : minecraft.level.getPlayerByUUID(subject);
            if (entity instanceof AbstractClientPlayer p) {
                skin = p.getSkin().texture();
                outer = p.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.HAT);
            } else
                skin =
                        DefaultPlayerSkin.get(new com.mojang.authlib.GameProfile(subject, "Client"))
                                .texture();
        }
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.setShaderLights(
                new org.joml.Vector3f(-.38f, -.51f, .77f).normalize(),
                new org.joml.Vector3f(.45f, -.18f, .85f).normalize());
        var pose = g.pose();
        pose.pushPose();
        camera.transform(pose);
        Mesh.cloth(pose, g.bufferSource(), Mesh.box(-5.4, 4.5, -2.65, 10.8, 4.8, 5.4), 0x315952);
        Mesh.cloth(pose, g.bufferSource(), Mesh.box(-2.7, 3.9, -2.2, 5.4, 1.1, 4.5), 0xbda77b);
        Mesh.head(pose, g.bufferSource(), skin, outer, Mesh.FULL);
        if (before ? existing : hasHair)
            Mesh.hair(pose, g.bufferSource(), before ? original : hair, lifted, lift, Mesh.FULL);
        pose.popPose();
        g.flush();
        if (work()) {
            double x = Math.clamp(mx, 8, width - 8), y = Math.clamp(my, 26, height - 60);
            var target = new Hands.Point(x, y);
            Vec3 locked =
                    lifted < 0
                            ? null
                            : camera.project(
                                    Mesh.root(lifted)
                                            .add(Mesh.N[Hair.face(lifted)].scale(.7 + lift)));
            boolean combOnLeft =
                    minecraft.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
            var comb =
                    locked == null
                            ? new Hands.Point(
                                    camera.cx + (combOnLeft ? -1 : 1) * camera.scale * 4.8,
                                    camera.cy + camera.scale * 3.5)
                            : new Hands.Point(locked.x, locked.y);
            if (Tools.has(minecraft.player, "barber_comb"))
                Hands.draw(g, width, height, comb, camera.scale, "barber_comb", 0, combOnLeft, 0);
            double age = (System.nanoTime() - snip) / 1.e9;
            double close = age < .23 ? Math.sin(Math.PI * Math.clamp(age / .23, 0, 1)) : 0;
            if (Tools.has(minecraft.player, Tools.item(stroke())))
                Hands.draw(
                        g,
                        width,
                        height,
                        target,
                        camera.scale,
                        Tools.item(stroke()),
                        stroke() == Hair.Stroke.CLIP ? guard : 0,
                        !combOnLeft,
                        close);
            g.flush();
            drawClippings(g);
            if (guide && overHead(my)) guides(g, mx, my);
        }
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        // Draw controls above the meshes in GUI depth.
        pose.pushPose();
        pose.translate(0, 0, 440);
        g.fill(0, 0, width, 26, 0xdf172421);
        g.fill(0, height - (work() ? 61 : booking() ? 68 : 33), width, height, 0xde172421);
        Component top =
                switch (mode) {
                    case "work" -> tr(subject == null ? "practice" : "working", other);
                    case "quote" -> tr("quote", other);
                    case "invite" -> tr("invite", other, price.display());
                    case "watch" -> tr("watch", other);
                    case "wait" -> tr("wait", other);
                    case "review" -> tr("review", price.display());
                    default -> tr("mirror");
                };
        g.drawCenteredString(font, top, width / 2, 9, 0xffefe6d4);
        if (work()) {
            int left = trayLeft();
            for (int i = 0; i < MAIN.length; i++) {
                int a = left + i * 22, b = height - 56;
                g.fill(a, b, a + 20, b + 20, i == tool ? 0xffba9359 : 0xff42514b);
                g.fill(a + 1, b + 1, a + 19, b + 19, 0xff24342f);
                g.renderItem(RealmBarber.stack(Tools.item(MAIN[i])), a + 2, b + 2);
                if (!Tools.has(minecraft.player, Tools.item(MAIN[i])))
                    g.fill(a, b, a + 20, b + 20, 0xa61c2521);
            }
            String name = tr("mode." + stroke().name().toLowerCase(Locale.ROOT)).getString();
            if (stroke() == Hair.Stroke.CLIP) name += "  #" + guard;
            if (stroke() == Hair.Stroke.DYE || stroke() == Hair.Stroke.TIPS)
                name +=
                        " · "
                                + Component.translatable(
                                                "color.minecraft."
                                                        + DyeColor.byId(colour - 1).getName())
                                        .getString();
            g.drawCenteredString(font, name, width / 2, height - 32, 0xffefe6d4);
            g.drawString(
                    font, tr("help_key"), width - font.width(tr("help_key")) - 6, 9, 0xffd9ceb8);
            if (!help) {
                String hint =
                        request.isEmpty()
                                ? tr(lifted >= 0
                                                ? "hint_lifted"
                                                : "hint_"
                                                        + (stroke() == Hair.Stroke.SHEAR
                                                                ? "shears"
                                                                : "stroke"))
                                        .getString()
                                : request;
                g.drawCenteredString(
                        font, font.plainSubstrByWidth(hint, width - 16), width / 2, 28, 0xfff0e7d6);
            }
        } else if (booking()) {
            g.drawCenteredString(font, quoteLabel(), width / 2, height - 64, 0xffece5cd);
        } else if ((mode.equals("review") || mode.equals("watch")) && error.getString().isEmpty())
            g.drawCenteredString(font, tr("compare"), width / 2, 28, 0xffffffff);
        if (help && work()) {
            int w = Math.min(255, width - 12), y = 32;
            for (var line : font.split(tr("help"), w - 12)) {
                g.fill(6, y - 2, 6 + w, y + 10, 0xf025332f);
                g.drawString(font, line, 11, y, 0xfff1e7d3);
                y += 11;
            }
        }
        if (!error.getString().isEmpty())
            g.drawCenteredString(font, error, width / 2, 28, 0xffffc490);
        super.render(g, mx, my, partial);
        pose.popPose();
    }

    private void guides(GuiGraphics g, int x, int y) {
        var h = camera.pick(hair, x, y, lifted, lift);
        if (h.cell() < 0) return;
        var p = g.pose();
        p.pushPose();
        p.translate(0, 0, 410);
        g.hLine(x - 4, x - 2, y, 0xfff4d89c);
        g.hLine(x + 2, x + 4, y, 0xfff4d89c);
        g.drawString(font, String.valueOf(hair.length(h.cell())), x + 6, y - 8, 0xfff4d89c);
        if (stroke() == Hair.Stroke.CLIP || stroke() == Hair.Stroke.BLEND) {
            for (int r : new int[] {2, 4}) {
                int face = Hair.face(h.cell());
                if (face == Hair.TOP) continue;
                for (int c = 0; c < 8; c++) {
                    int i = Hair.id(face, c, r);
                    if (Hair.active(i)) {
                        var q =
                                camera.project(
                                        Mesh.root(i)
                                                .add(
                                                        Mesh.N[face].scale(
                                                                .15 + hair.length(i) * .27)));
                        g.fill((int) q.x, (int) q.y, (int) q.x + 2, (int) q.y + 1, 0xffe5b767);
                    }
                }
            }
        }
        p.popPose();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (work()
                && y >= height - 57
                && y <= height - 36
                && x >= trayLeft()
                && x < trayLeft() + MAIN.length * 22) {
            switchTool((int) ((x - trayLeft()) / 22));
            return true;
        }
        if (!overHead(y) || booking()) return false;
        camera();
        var hit = camera.pick(hair, x, y, lifted, lift);
        if (button == 2 || (!work() || hit.cell() < 0 && lifted < 0) && button == 0) {
            orbit = true;
            return true;
        }
        if (!work()) return false;
        if (button == 1 && Tools.has(minecraft.player, "barber_comb")) {
            lifted = hit.cell();
            lift = lifted >= 0 ? .45 : 0;
            combing = lifted >= 0;
            startY = y;
            return true;
        }
        if (button == 0) {
            dragging = true;
            touched.clear();
            send("begin", 0);
            lastX = x;
            lastY = y;
            strokeAt(x, y);
            return true;
        }
        return false;
    }

    private void drawClippings(GuiGraphics g) {
        long now = System.nanoTime();
        while (!clippings.isEmpty() && now - clippings.peekFirst().time > 460_000_000L)
            clippings.removeFirst();
        var pose = g.pose();
        pose.pushPose();
        pose.translate(0, 0, 402);
        for (var c : clippings) {
            double t = (now - c.time) / 1.e9;
            int x = (int) (c.x + c.drift * t * camera.scale),
                    y = (int) (c.y + camera.scale * t * (t * 13 - 1));
            int size = Math.max(1, (int) (camera.scale * .12));
            g.fill(x, y, x + size, y + size + 1, 0xff000000 | c.colour);
        }
        pose.popPose();
    }

    private void strokeAt(double x, double y) {
        var op = stroke();
        int arg = setting();
        if (!Tools.allowed(minecraft.player, op, arg)) {
            error = tr("tool_missing");
            return;
        }
        int cell;
        if (op == Hair.Stroke.SHEAR && lifted >= 0) {
            cell = lifted;
            Vec3 n = Mesh.N[Hair.face(cell)], root = Mesh.root(cell);
            Vec3 a = camera.project(root),
                    b = camera.project(root.add(n.scale(.2 + hair.length(cell) * .36 + lift)));
            double dx = b.x - a.x, dy = b.y - a.y, ds = dx * dx + dy * dy;
            double at = Math.clamp(((x - a.x) * dx + (y - a.y) * dy) / Math.max(1, ds), 0., 1.);
            if (Math.hypot(x - a.x - at * dx, y - a.y - at * dy) > camera.scale * .95) return;
            arg =
                    Math.clamp(
                            (int) Math.floor(at * hair.length(cell)),
                            0,
                            Math.max(0, hair.length(cell) - 1));
        } else {
            cell = camera.pick(hair, x, y, lifted, lift).cell();
            if (cell < 0) return;
            if (op == Hair.Stroke.SHEAR) arg = Math.max(0, hair.length(cell) - 1);
        }
        if (touched.get(cell)) return;
        touched.set(cell);
        int oldLength = hair.length(cell), pigment = hair.tipColour(cell);
        if (!hair.apply(op, cell, arg)) return;
        long now = System.nanoTime();
        if (hair.length(cell) < oldLength) {
            if (clippings.size() >= 24) clippings.removeFirst();
            clippings.addLast(new Clipping(x, y, ((cell * 17) % 13 - 6) * .25, pigment, now));
        }
        if ((op == Hair.Stroke.CLIP
                        || op == Hair.Stroke.BLEND
                        || op == Hair.Stroke.DETAIL
                        || op == Hair.Stroke.STENCIL)
                && now - lastBuzz > 160_000_000L) {
            minecraft.player.playSound(
                    RealmBarber.BUZZ.get(), .23f, op == Hair.Stroke.DETAIL ? 1.18f : 1f);
            lastBuzz = now;
        }
        error = Component.empty();
        BarberNet.send(token, "cut", op.ordinal() << 8 | arg, new int[] {cell}, "");
        if (op == Hair.Stroke.SHEAR) {
            snip = System.nanoTime();
            minecraft.player.playSound(SoundEvents.SHEEP_SHEAR, .27f, 1.18f);
            combing = false;
            lifted = -1;
            lift = 0;
        }
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (orbit) {
            rotate(dx * .85);
            camera.pitch = Math.clamp(camera.pitch + dy * .55, -18, 76);
            return true;
        }
        if (combing && button == 1) {
            lift = Math.clamp(.45 + (startY - y) / camera.scale, 0, 2.5);
            return true;
        }
        if (dragging && button == 0 && overHead(y)) {
            int steps =
                    Math.clamp(
                            (int)
                                    Math.ceil(
                                            Math.hypot(x - lastX, y - lastY)
                                                    / Math.max(2, camera.scale * .55)),
                            1,
                            32);
            for (int i = 1; i <= steps; i++)
                strokeAt(
                        Mth.lerp((double) i / steps, lastX, x),
                        Mth.lerp((double) i / steps, lastY, y));
            lastX = x;
            lastY = y;
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) dragging = false;
        if (button == 1) combing = false;
        orbit = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (work()) {
            changeSetting(dy > 0 ? 1 : -1);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (note != null && note.isFocused()) return super.keyPressed(key, scan, modifiers);
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            rotate(key == GLFW.GLFW_KEY_LEFT ? -15 : 15);
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            camera.pitch = Math.clamp(camera.pitch + (key == GLFW.GLFW_KEY_UP ? 10 : -10), -18, 76);
            return true;
        }
        if (work()) {
            if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_6) {
                switchTool(key - GLFW.GLFW_KEY_1);
                return true;
            }
            switch (key) {
                case GLFW.GLFW_KEY_H -> {
                    help = !help;
                    return true;
                }
                case GLFW.GLFW_KEY_G -> {
                    guide = !guide;
                    return true;
                }
                case GLFW.GLFW_KEY_V -> {
                    alternate = !alternate;
                    return true;
                }
                case GLFW.GLFW_KEY_T -> {
                    send("texture", (hair.texture + 1) % 3);
                    return true;
                }
                case GLFW.GLFW_KEY_Z -> {
                    if (hasControlDown()) {
                        send("undo", 0);
                        return true;
                    }
                }
            }
        }
        if (key == GLFW.GLFW_KEY_SPACE && (mode.equals("review") || mode.equals("watch"))) {
            before = true;
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_SPACE) before = false;
        return super.keyReleased(key, scan, modifiers);
    }
}
