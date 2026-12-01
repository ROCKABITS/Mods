package pt.realmbarber.client;

import static pt.realmbarber.client.WorldCut.tr;

import com.mojang.blaze3d.platform.Lighting;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;

import org.lwjgl.glfw.GLFW;

import pt.realmbarber.*;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;

/** Cursor-driven close-up sharing its mesh and stroke operations with the in-world tools. */
final class CutScreen extends Screen {
    private static final List<String> TOOLS =
            List.of(
                    "hair_clipper",
                    "detail_trimmer",
                    "barber_shears",
                    "barber_comb",
                    "folding_razor",
                    "tint_brush",
                    "growth_tonic");
    private final WorldCut visit;
    private final HeadView view = new HeadView();
    private List<String> tools = List.of();
    private List<Integer> guards = List.of();
    private boolean orbit, held, settings, help, waiting, keyboardFocus;
    private int displayedTexture;
    private UUID displayedRequest;
    private double pointerX, pointerY;
    private int dockY, dockX, dockWidth, cell;
    private static final int INK = 0xffeff3ef, EDGE = 0xffa8cec1, SURFACE = 0xf22b3535;

    CutScreen(WorldCut visit) {
        super(tr("title"));
        this.visit = visit;
        view.pitch = 4;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int x, int y, float partial) {}

    @Override
    protected void init() {
        endStroke();
        tools = carriedTools();
        String selection = visit.tool();
        if (!tools.contains(selection)) {
            selection = tools.isEmpty() ? "" : tools.getFirst();
            settings = false;
            visit.alternate = false;
        }
        visit.studioTool = selection;
        displayedTexture = visit.hair.texture;
        displayedRequest = visit.pendingAssistant;
        guards = availableGuards();
        if (!guards.isEmpty() && !guards.contains(visit.guard))
            visit.guard = Tools.fitted(Tools.clipper(minecraft.player));
        int finishWidth = visit.lead ? font.width(tr("studio.finish")) + 12 : 0;
        cell = Math.clamp((width - finishWidth - 20) / 10, 16, 20);
        dockWidth = (tools.size() + 2) * cell + finishWidth + 4
                + (!selection.isEmpty() ? cell + 1 : 0);
        dockX = (width - dockWidth) / 2;
        dockY = height - 24;
        frame();
        int x = dockX;
        for (var id : tools) {
            var item = RealmBarber.stack(id);
            control(
                    x,
                    dockY,
                    cell - 1,
                    item.getHoverName(),
                    Component.empty(),
                    item,
                    -1,
                    id.equals(selection),
                    () -> {
                        if (id.equals(visit.tool())) settings = !settings;
                        else {
                            visit.studioTool = id;
                            visit.alternate = false;
                            settings = false;
                        }
                        help = false;
                        rebuildWidgets();
                    });
            x += cell;
        }
        if (!visit.tool().isEmpty()) {
            boolean brush = visit.tool().equals("tint_brush");
            Component value =
                    switch (visit.tool()) {
                        case "hair_clipper" -> Component.literal("#" + visit.guard);
                        default -> Component.literal("" + (2 * visit.radius() + 1));
                    };
            control(
                    x,
                    dockY,
                    cell,
                    tr(selection.equals("barber_comb") ? "studio.comb_settings" : "studio.settings"),
                    value,
                    ItemStack.EMPTY,
                    brush ? Hair.COLOURS[visit.colour] : -1,
                    settings,
                    () -> {
                        settings = !settings;
                        help = false;
                        rebuildWidgets();
                    });
            x += cell + 1;
        }
        x += 2;
        control(
                x,
                dockY,
                cell - 1,
                tr("undo"),
                Component.literal("↶"),
                ItemStack.EMPTY,
                -1,
                false,
                this::undo);
        x += cell;
        control(
                x,
                dockY,
                cell - 1,
                tr("studio.help"),
                Component.literal("?"),
                ItemStack.EMPTY,
                -1,
                help,
                this::toggleHelp);
        x += cell + 2;
        if (visit.lead) control(
                x,
                dockY,
                finishWidth,
                tr("finish"),
                tr("studio.finish"),
                ItemStack.EMPTY,
                -1,
                false,
                () -> submit("finish"));
        var library = tr("library.title");
        control(6, 6, font.width(library) + 12, library, library, ItemStack.EMPTY, -1, false,
                () -> {
                    endStroke();
                    minecraft.setScreen(new LibraryScreen(this, visit.token, visit));
                });
        var mirror = visit.mirrorLabel();
        int mirrorWidth = font.width(mirror) + 12;
        control(width - mirrorWidth - 6, 6, mirrorWidth,
                tr("mirror.control", WorldCut.MIRROR.getTranslatedKeyMessage(), mirror),
                mirror, ItemStack.EMPTY, -1, visit.mirrored, this::toggleMirror);
        if (displayedRequest != null) {
            UUID pending = displayedRequest;
            var accept = tr("assist_accept");
            var refuse = tr("assist_refuse");
            int acceptWidth = font.width(accept) + 12, refuseWidth = font.width(refuse) + 12;
            int left = (width - acceptWidth - refuseWidth - 3) / 2;
            control(left, 39, acceptWidth, accept, accept, ItemStack.EMPTY, -1, false,
                    () -> visit.answerAssistant(pending, true));
            control(left + acceptWidth + 3, 39, refuseWidth, refuse, refuse, ItemStack.EMPTY, -1, false,
                    () -> visit.answerAssistant(pending, false));
        }
        if (settings) addSettings();
    }

    private List<String> carriedTools() {
        return TOOLS.stream().filter(id -> Tools.has(minecraft.player, id)).toList();
    }

    private List<Integer> availableGuards() {
        if (!visit.tool().equals("hair_clipper")) return List.of();
        return IntStream.rangeClosed(0, 3)
                .filter(guard -> Tools.allowed(minecraft.player, Hair.Stroke.CLIP, guard))
                .boxed()
                .toList();
    }

    private void frame() {
        var surface = visit.surface();
        double bottom = Math.max(7, surface.lowestTip), top = surface.highestExtent;
        view.scale = Math.max(1, Math.min((width - 16) / 16., (dockY - 10) / (bottom + top)));
        view.cx = width * .5;
        view.cy = (dockY - 4) * .5 - (bottom - top) * view.scale * .5;
    }

    private boolean adjustable() {
        return switch (visit.tool()) {
            case "hair_clipper", "detail_trimmer", "tint_brush", "growth_tonic" -> true;
            default -> false;
        };
    }

    private void control(
            int x,
            int y,
            int w,
            Component label,
            Component text,
            ItemStack item,
            int rgb,
            boolean selected,
            Runnable action) {
        var b =
                new Button(x, y, w, 20, label, unused -> action.run(), supplier -> supplier.get()) {
                    @Override
                    protected void renderWidget(GuiGraphics g, int mx, int my, float t) {
                        int left = getX(), top = getY();
                        g.fill(
                                left,
                                top,
                                left + w,
                                top + 20,
                                isHoveredOrFocused() ? 0xff465856 : SURFACE);
                        if (selected) g.fill(left + 2, top + 17, left + w - 2, top + 19, EDGE);
                        if (!item.isEmpty()) {
                            g.renderItem(item, left + (w - 16) / 2, top + 1);
                        } else if (rgb >= 0) {
                            g.fill(
                                    left + w / 2 - 5,
                                    top + 4,
                                    left + w / 2 + 5,
                                    top + 14,
                                    0xff000000 | rgb);
                        } else
                            g.drawCenteredString(
                                    font, text, left + w / 2, top + 6, INK);
                        if (isFocused() && keyboardFocus)
                            g.renderOutline(left, top, w, 20, 0xfff3eee3);
                    }
                };
        if (!text.equals(label)) b.setTooltip(Tooltip.create(label));
        addRenderableWidget(b);
    }

    private void addSettings() {
        String tool = visit.tool();
        boolean brush = tool.equals("tint_brush");
        int count = brush ? 16 : guards.size(), columns = brush ? 8 : 6;
        int span = columns * cell;
        int left = Math.clamp(dockX + tools.size() * cell - span / 2, 4,
                Math.max(4, width - span - 4));
        int sizeY = dockY - (adjustable() ? 44 : 23);
        int colourTop = sizeY - 21 * ((count + 7) / 8);
        for (int i = 0; i < count; i++) {
            int value = brush ? i + 1 : guards.get(i);
            Component name =
                    brush
                            ? Component.translatable(
                                    "color.minecraft." + DyeColor.byId(i).getName())
                            : tr("guard_set", value);
            int step = brush ? cell : span / count;
            control(
                    left + (i % 8) * step,
                    colourTop + (i / 8) * 21,
                    step - 1,
                    name,
                    brush ? Component.empty() : Component.literal("#" + value),
                    ItemStack.EMPTY,
                    brush ? Hair.COLOURS[value] : -1,
                    brush ? value == visit.colour : value == visit.guard,
                    () -> {
                        if (brush) visit.colour = value;
                        else {
                            visit.guard = value;
                            visit.command("guard", value);
                        }
                        settings = false;
                        rebuildWidgets();
                    });
        }
        for (int i = 0; i < 3; i++) {
            int radius = i, x = left + span * i / 3;
            var sizeName = tr("size." + i);
            control(
                    x,
                    sizeY,
                    left + span * (i + 1) / 3 - x - 1,
                    tr("area", sizeName, 2 * i + 1),
                    Component.literal((2 * i + 1) + " px"),
                    ItemStack.EMPTY,
                    -1,
                    visit.radius() == i,
                    () -> {
                        visit.setRadius(radius);
                        settings = false;
                        rebuildWidgets();
                    });
        }
        if (tool.equals("barber_comb")) addCombSettings(left, span, sizeY);
        if (!adjustable()) return;
        var label = switch (tool) {
            case "hair_clipper" -> tr(visit.alternate ? "mode.blend" : "mode.clip");
            case "tint_brush" -> tr(visit.alternate ? "mode.tips" : "mode.dye");
            case "growth_tonic" -> visit.tonicModeLabel();
            default -> tr(visit.alternate ? "mode.stencil" : "mode.detail");
        };
        int sw = Math.max(columns * cell - 1, font.width(label) + 14);
        control(
                Math.min(left, width - sw - 4),
                dockY - 23,
                sw,
                label,
                label,
                ItemStack.EMPTY,
                -1,
                false,
                this::toggleMode);
    }

    private void addCombSettings(int left, int span, int sizeY) {
        var textures = List.of(Hair.Texture.STRAIGHT, Hair.Texture.WAVY,
                Hair.Texture.CURLY, Hair.Texture.COILY);
        for (int i = 0; i < textures.size(); i++) {
            var texture = textures.get(i);
            var label = tr("texture." + texture.name().toLowerCase(Locale.ROOT));
            combOption(left, span, sizeY - 105 + i / 2 * 21, i % 2, 2, label, label,
                    displayedTexture == texture.ordinal(),
                    () -> visit.command("texture", texture.ordinal()));
        }
        combForm(left, span, sizeY - 63, 0, 2, null);
        combForm(left, span, sizeY - 63, 1, 2, Hair.Form.LOOSE);
        combForm(left, span, sizeY - 42, 0, 3, Hair.Form.LOCS);
        combForm(left, span, sizeY - 42, 1, 3, Hair.Form.BRAIDS);
        combForm(left, span, sizeY - 42, 2, 3, Hair.Form.TWISTS);
        if (visit.combStyle != null && visit.combStyle != Hair.Form.LOOSE) {
            for (int thickness = 1; thickness <= Hair.Form.THICKNESSES; thickness++) {
                int value = thickness;
                var name = tr("size." + (value - 1));
                combOption(left, span, sizeY - 21, value - 1, Hair.Form.THICKNESSES,
                        tr("form.thickness", name), name, visit.combThickness == value, () -> {
                            visit.combThickness = value;
                            settings = false;
                            rebuildWidgets();
                        });
            }
        }
    }

    private void combForm(int left, int span, int y, int column, int columns, Hair.Form form) {
        var label = visit.combStyleLabel(form);
        combOption(left, span, y, column, columns, label, label, visit.combStyle == form, () -> {
            visit.selectCombStyle(form);
            if (form == null || form == Hair.Form.LOOSE) settings = false;
            rebuildWidgets();
        });
    }

    private void combOption(int left, int span, int y, int column, int columns, Component label,
                            Component text, boolean selected, Runnable action) {
        int x = left + span * column / columns;
        control(x, y, left + span * (column + 1) / columns - x - 1, label, text,
                ItemStack.EMPTY, -1, selected, action);
    }

    private void toggleMode() {
        endStroke();
        visit.alternate = !visit.alternate;
        rebuildWidgets();
    }

    private void toggleHelp() {
        settings = false;
        help = !help;
        rebuildWidgets();
    }

    private void undo() {
        endStroke();
        visit.lifted = -1;
        visit.command("undo", 0);
    }

    private void toggleMirror() {
        held = false;
        visit.toggleMirror();
        rebuildWidgets();
    }

    private void submit(String action) {
        if (!waiting) {
            endStroke();
            waiting = true;
            visit.command(action, 0);
        }
    }

    private void endStroke() {
        held = false;
        visit.stop();
    }

    @Override
    public void removed() {
        endStroke();
        visit.studioTool = null;
        visit.alternate = false;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(null);
    }

    private HairSurface.Hit hit(double x, double y) {
        return y >= dockY - 2 || settings || help ? null : view.pick(visit.surface(), x, y);
    }

    @Override
    public void tick() {
        if (waiting) return;
        if (!tools.equals(carriedTools()) || !guards.equals(availableGuards())
                || !Objects.equals(displayedRequest, visit.pendingAssistant)
                || settings && displayedTexture != visit.hair.texture) rebuildWidgets();
        if (held) visit.pass(hit(pointerX, pointerY));
    }

    @Override
    public boolean mouseClicked(double x, double y, int btn) {
        pointerX = x;
        pointerY = y;
        keyboardFocus = false;
        if (waiting) return true;
        if (super.mouseClicked(x, y, btn)) return true;
        if (settings || help) {
            settings = false;
            help = false;
            rebuildWidgets();
            return true;
        }
        if (y >= dockY - 2) return true;
        if (btn == 1 || btn == 2) {
            endStroke();
            orbit = true;
            return true;
        }
        if (btn == 0 && !visit.tool().isEmpty()) {
            var h = hit(x, y);
            if (h != null) {
                visit.begin();
                held = true;
                visit.pass(h);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double x, double y, int btn, double dx, double dy) {
        pointerX = x;
        pointerY = y;
        if (orbit) {
            view.yaw += dx * .85;
            view.pitch = Math.clamp(view.pitch + dy * .65, -90, 90);
            return true;
        }
        if (held && !visit.tool().equals("growth_tonic")) visit.pass(hit(x, y));
        return held || super.mouseDragged(x, y, btn, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int btn) {
        if (btn == 0) {
            endStroke();
            frame();
        }
        if (btn == 1 || btn == 2) orbit = false;
        return super.mouseReleased(x, y, btn);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (waiting) return true;
        if (key == GLFW.GLFW_KEY_ESCAPE && (settings || help)) {
            settings = false;
            help = false;
            rebuildWidgets();
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) {
            keyboardFocus = true;
            return super.keyPressed(key, scan, mods);
        }
        if (keyboardFocus
                && getFocused() != null
                && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE))
            return super.keyPressed(key, scan, mods);
        if (WorldCut.FINISH.matches(key, scan)) {
            if (visit.lead) submit("finish");
            return true;
        }
        if (WorldCut.CANCEL.matches(key, scan)) {
            submit("cancel");
            return true;
        }
        if (WorldCut.STUDIO.matches(key, scan)) {
            onClose();
            return true;
        }
        if (WorldCut.HELP.matches(key, scan)) {
            toggleHelp();
            return true;
        }
        if (WorldCut.MIRROR.matches(key, scan)) return true;
        if (WorldCut.SIZE.matches(key, scan) && !visit.tool().isEmpty()) {
            endStroke();
            visit.setRadius((visit.radius() + 1) % 3);
            rebuildWidgets();
            return true;
        }
        if (WorldCut.MODE.matches(key, scan) && adjustable()) {
            toggleMode();
            return true;
        }
        if (WorldCut.MODE.matches(key, scan) && visit.tool().equals("barber_comb")) {
            visit.cycleCombStyle();
            rebuildWidgets();
            return true;
        }
        if (WorldCut.TEXTURE.matches(key, scan) && Tools.has(minecraft.player, "barber_comb")) {
            endStroke();
            visit.cycleTexture();
            return true;
        }
        if (hasControlDown() && key == GLFW.GLFW_KEY_Z) {
            undo();
            return true;
        }
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> view.yaw -= 15;
            case GLFW.GLFW_KEY_RIGHT -> view.yaw += 15;
            case GLFW.GLFW_KEY_UP -> view.pitch = Math.min(90, view.pitch + 15);
            case GLFW.GLFW_KEY_DOWN -> view.pitch = Math.max(-90, view.pitch - 15);
            default -> {
                return super.keyPressed(key, scan, mods);
            }
        }
        endStroke();
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (!waiting && WorldCut.MIRROR.matches(key, scan)) {
            toggleMirror();
            return true;
        }
        return super.keyReleased(key, scan, mods);
    }

    private void renderHead(GuiGraphics g) {
        ResourceLocation skin = Mesh.DUMMY;
        boolean outer = false;
        if (visit.subject != null) {
            var entity = minecraft.level.getPlayerByUUID(visit.subject);
            if (entity instanceof AbstractClientPlayer player) {
                skin = player.getSkin().texture();
                outer = player.isModelPartShown(PlayerModelPart.HAT);
            } else skin = DefaultPlayerSkin.get(visit.subject).texture();
        } else if (minecraft.level.getBlockEntity(visit.station) instanceof StationData station
                && station.model != null) {
            skin =
                    minecraft
                            .getSkinManager()
                            .getInsecureSkin(station.model.gameProfile())
                            .texture();
            outer = true;
        }
        var pose = g.pose();
        pose.pushPose();
        view.transform(pose);
        // Keep the jaw exposed when inspecting the underside.
        if (view.pitch > -35) {
            Mesh.barberCape(pose, g.bufferSource(), skin);
            Mesh.cloth(pose, g.bufferSource(), Mesh.box(-2.7, 4.1, -2.2, 5.4, .9, 4.5), 0xbda77b);
            if (minecraft.level.getBlockEntity(visit.station) instanceof StationData station)
                Mesh.capeCuttings(pose, g.bufferSource(), station.capeCuttings(), 4.49, 2.74, Mesh.FULL);
        }
        Mesh.head(pose, g.bufferSource(), skin, outer, Mesh.FULL);
        visit.surface().render(pose, g.bufferSource(), Mesh.FULL, HairSurface.Fall.STANDING);
        pose.popPose();
        g.flush();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        if (minecraft.level == null || minecraft.player == null) return;
        pointerX = mx;
        pointerY = my;
        renderBlurredBackground(partial);
        g.fill(0, 0, width, height, 0x99313a39);
        g.enableScissor(0, 0, width, dockY - 2);
        com.mojang.blaze3d.systems.RenderSystem.setShaderLights(
                new org.joml.Vector3f(-.38f, -.51f, .77f).normalize(),
                new org.joml.Vector3f(.45f, -.18f, .85f).normalize());
        renderHead(g);
        if (!orbit
                && !visit.tool().isEmpty()
                && hit(mx, my) != null
                && !minecraft.player.isInvisible()) {
            var pose = g.pose();
            pose.pushPose();
            pose.translate(mx, my, 440);
            float handScale = (float) view.scale * 5.5f;
            pose.scale(handScale, -handScale, handScale);
            Hands.render(
                    pose,
                    g.bufferSource(),
                    Mesh.FULL,
                    partial,
                    visit,
                    RealmBarber.stack(visit.tool()),
                    true,
                    true);
            pose.popPose();
            g.flush();
        }
        g.disableScissor();
        Lighting.setupFor3DItems();
        var p = g.pose();
        p.pushPose();
        p.translate(0, 0, 650);
        g.fill(dockX - 2, dockY - 2, dockX + dockWidth, dockY + 22, 0xef1c2525);
        if (displayedRequest != null) {
            var request = tr("assist_question", visit.pendingName);
            int panel = font.width(request) / 2 + 5;
            g.fill(width / 2 - panel, 27, width / 2 + panel, 39, SURFACE);
            g.drawCenteredString(font, request, width / 2, 29, INK);
        } else if (visit.team) {
            g.drawCenteredString(font, tr(visit.lead ? "assist_lead" : "assist_partner"),
                    width / 2, 29, INK);
        }
        if (tools.isEmpty() && !help)
            g.drawCenteredString(font, tr("studio.no_tools"), width / 2, dockY - 15, INK);
        if (!settings && !help && visit.tool().equals("barber_comb"))
            g.drawCenteredString(font, tr("comb_mode", WorldCut.MODE.getTranslatedKeyMessage(),
                    visit.combStyleLabel(visit.combStyle)), width / 2, dockY - 15, INK);
        if (!settings && !help && visit.tool().equals("growth_tonic"))
            g.drawCenteredString(font, tr("tonic_mode", WorldCut.MODE.getTranslatedKeyMessage(),
                    visit.tonicModeLabel()), width / 2, dockY - 15, INK);
        if (help) {
            Component tips =
                    tr(
                            "studio.instructions",
                            WorldCut.CANCEL.getTranslatedKeyMessage(),
                            WorldCut.TEXTURE.getTranslatedKeyMessage(),
                            WorldCut.STUDIO.getTranslatedKeyMessage(),
                            WorldCut.SIZE.getTranslatedKeyMessage());
            if (!visit.request.isBlank())
                tips = Component.literal(visit.request + "\n").append(tips);
            int w = Math.min(width - 12, 220);
            var lines = font.split(tips, w - 10);
            int top = dockY - 6 - 10 * lines.size();
            int x = (width - w) / 2;
            g.fill(x, top - 4, x + w, dockY - 3, SURFACE);
            for (var line : lines) {
                g.drawString(font, line, x + 5, top, INK, false);
                top += 10;
            }
        }
        super.render(g, mx, my, partial);
        p.popPose();
    }
}
