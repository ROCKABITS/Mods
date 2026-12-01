package pt.realmbarber.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerModelPart;

import org.joml.Vector3f;

import pt.realmbarber.BarberNet;
import pt.realmbarber.Hair;
import pt.realmbarber.HairPreset;
import pt.realmbarber.PortableCut;

import java.util.*;

final class LibraryScreen extends Screen {
    private enum Tab { PRESETS, SAVED, CODE }

    private record Choice(String key, Component name, Hair hair, boolean preset) {
        static Choice read(CompoundTag tag) {
            return new Choice(tag.getString("Key"), Component.literal(tag.getString("Name")),
                    Hair.load(tag.getCompound("Hair")), false);
        }
    }

    private static final List<Choice> PRESETS = Arrays.stream(HairPreset.values())
            .map(preset -> new Choice(preset.id(), text("preset." + preset.id()), preset.create(), true))
            .toList();
    private static final int PANEL = 0xff1a2524, SURFACE = 0xff263433;
    private static final int INK = 0xffeee8dc, MUTED = 0xffacc7be;
    private static final int ROW_HEIGHT = 19;

    final UUID token;
    private final Screen parent;
    private final WorldCut visit;
    private final HeadView camera = new HeadView();
    private List<Choice> saved = List.of();
    private Choice lookup;
    private Tab tab = Tab.PRESETS;
    private Component notice = Component.empty();
    private String selected = PRESETS.getFirst().key(), name = "", code = "";
    private boolean opened, current, orbit;
    private Button codeApply, codeSave;
    private int x, y, w, h, left, listWidth, right, previewWidth, rows, page;

    LibraryScreen(Screen parent, UUID token, WorldCut visit) {
        super(text("title"));
        this.parent = parent;
        this.token = token;
        this.visit = visit;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("barber.library." + key, args);
    }

    private void send(String action, int value, String input) {
        BarberNet.send(token, "lib_" + action, value, new int[0], input);
    }

    void update(CompoundTag data) {
        current = data.contains("Hair", Tag.TAG_COMPOUND);
        if (parent instanceof BarberScreen mirror) mirror.updateMirror(data);
        saved = data.getList("Cuts", Tag.TAG_COMPOUND).stream()
                .map(tag -> Choice.read((CompoundTag) tag)).toList();
        if (data.contains("Lookup", Tag.TAG_COMPOUND)) {
            var match = Choice.read(data.getCompound("Lookup"));
            if (data.getString("LookupInput").equals(code.strip())) lookup = match;
        }
        String stored = data.getString("Selected");
        String status = data.getString("Notice");
        if (!stored.isEmpty()) {
            selectTab(Tab.SAVED);
            selected = stored;
            for (int i = 0; i < saved.size(); i++)
                if (saved.get(i).key().equals(stored)) page = i / rows;
            name = "";
        } else if (tab == Tab.SAVED && !saved.isEmpty() && choice() == null) {
            selected = saved.getFirst().key();
            page = 0;
        }
        notice = status.isEmpty() ? Component.empty() : text(status);
        rebuildWidgets();
    }

    @Override
    protected void init() {
        w = Math.min(484, width - 16);
        h = Math.min(304, height - 14);
        x = (width - w) / 2;
        y = (height - h) / 2;
        left = x + 10;
        listWidth = (w - 26) / 2;
        right = left + listWidth + 6;
        previewWidth = x + w - right - 10;
        rows = Math.max(1, (h - 126) / ROW_HEIGHT);
        int tabWidth = (w - 20) / 3;
        for (Tab entry : Tab.values()) {
            var button = button(text(entry.name().toLowerCase(Locale.ROOT)),
                    left + entry.ordinal() * tabWidth, y + 28, tabWidth - 2, () -> {
                        selectTab(entry);
                        rebuildWidgets();
                    });
            button.active = tab != entry;
        }

        codeApply = codeSave = null;
        if (tab == Tab.CODE) addCode();
        else addChoices();

        var choice = choice();
        int bottom = y + h - 24;
        if (choice != null) {
            String label = visit == null ? "equip" : "apply";
            String reference = tab == Tab.CODE ? code.strip() : choice.key();
            var apply = button(text(label), right, bottom, previewWidth,
                    () -> send("apply", choice.preset() ? 1 : 0, reference));
            if (tab == Tab.CODE) codeApply = apply;
            if (!choice.preset() && tab == Tab.SAVED) {
                int half = (previewWidth - 3) / 2;
                button(text("copy"), right, bottom - 21, half, () -> {
                    minecraft.keyboardHandler.setClipboard(
                            PortableCut.encode(choice.name().getString(), choice.hair()));
                    notice = text("copied");
                });
                button(text("remove"), right + half + 3, bottom - 21, previewWidth - half - 3,
                        () -> send("remove", 0, choice.key()));
            } else if (tab == Tab.CODE) {
                codeSave = button(text("import"), right, bottom - 21, previewWidth,
                        () -> send("import", 0, reference));
                codeSave.active = saved.stream().noneMatch(entry -> entry.key().equals(choice.key()));
            }
        }
        button(text("back"), left, bottom, Math.min(90, listWidth), this::onClose);
        if (!opened) {
            opened = true;
            send("open", 0, "");
        }
    }

    private void selectTab(Tab tab) {
        this.tab = tab;
        page = 0;
        selected = tab == Tab.PRESETS ? PRESETS.getFirst().key()
                : tab == Tab.SAVED && !saved.isEmpty() ? saved.getFirst().key() : "";
        notice = Component.empty();
    }

    private List<Choice> choices() {
        return tab == Tab.PRESETS ? PRESETS : saved;
    }

    private Choice choice() {
        if (tab == Tab.CODE) return lookup;
        return choices().stream().filter(entry -> entry.key().equals(selected)).findFirst().orElse(null);
    }

    private void addChoices() {
        var entries = choices();
        int pages = Math.max(1, (entries.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        for (int i = 0; i < rows && page * rows + i < entries.size(); i++) {
            Choice entry = entries.get(page * rows + i);
            var row = button(entry.name(), left, y + 51 + i * ROW_HEIGHT, listWidth, () -> {
                selected = entry.key();
                notice = Component.empty();
                rebuildWidgets();
            });
            row.active = !selected.equals(entry.key());
        }
        if (pages > 1) {
            int nav = y + 51 + rows * ROW_HEIGHT;
            button(Component.literal("‹"), left, nav, 23, () -> changePage(-1)).active = page > 0;
            button(Component.literal("›"), left + listWidth - 23, nav, 23,
                    () -> changePage(1)).active = page < pages - 1;
        }
        if (tab == Tab.SAVED) {
            int editY = y + h - 66;
            var input = new EditBox(font, left, editY, listWidth, 17, text("name"));
            input.setMaxLength(32);
            input.setHint(text("name"));
            input.setValue(name);
            input.setResponder(value -> name = value);
            addRenderableWidget(input);
            var save = button(text("save_current"), left, editY + 21, listWidth,
                    () -> send("save", 0, name));
            save.active = current;
        }
    }

    private void changePage(int delta) {
        page += delta;
        rebuildWidgets();
    }

    private void addCode() {
        var input = new EditBox(font, left, y + 55, listWidth, 18, text("key"));
        input.setMaxLength(PortableCut.MAX_CODE_LENGTH);
        input.setHint(text("key"));
        input.setValue(code);
        addRenderableWidget(input);
        input.setResponder(value -> {
            code = value;
            lookup = null;
            notice = Component.empty();
            if (codeApply != null) codeApply.active = false;
            if (codeSave != null) codeSave.active = false;
        });
        button(text("find"), left, y + 78, listWidth, () -> {
            lookup = null;
            send("lookup", 0, code);
            rebuildWidgets();
        });
    }

    private Button button(Component label, int x, int y, int width, Runnable onClick) {
        Component caption = label;
        if (font.width(label) > width - 8)
            caption = Component.literal(font.plainSubstrByWidth(label.getString(), width - 14) + "…");
        var builder = Button.builder(caption, button -> onClick.run()).bounds(x, y, width, 17);
        if (caption != label) builder.tooltip(Tooltip.create(label));
        return addRenderableWidget(builder.build());
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float tick) {}

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float tick) {
        renderBlurredBackground(tick);
        g.fill(0, 0, width, height, 0xa2141d1b);
        g.fill(x, y, x + w, y + h, PANEL);
        g.fill(x, y, x + w, y + 2, MUTED);
        g.fill(right, y + 50, right + previewWidth, y + h - 48, SURFACE);
        g.drawString(font, title, left, y + 11, INK, false);
        var choice = choice();
        if (choice != null) {
            drawPreview(g, choice.hair());
            g.drawCenteredString(font, shorten(choice.name(), previewWidth - 6),
                    right + previewWidth / 2, y + 54, INK);
            if (!choice.preset() && !choice.key().isEmpty())
                g.drawCenteredString(font, choice.key(), right + previewWidth / 2,
                        y + h - 65, MUTED);
        }
        int pages = (choices().size() + rows - 1) / rows;
        if (tab != Tab.CODE && pages > 1)
            g.drawCenteredString(font, (page + 1) + "/" + pages, left + listWidth / 2,
                    y + 56 + rows * ROW_HEIGHT, MUTED);
        if (tab == Tab.SAVED && saved.isEmpty())
            g.drawString(font, shorten(text("empty"), listWidth), left + 2, y + 57, MUTED, false);
        if (tab == Tab.CODE && lookup == null)
            g.drawWordWrap(font, text("code_help"), left + 1, y + 103, listWidth - 2, MUTED);
        if (!notice.getString().isBlank())
            g.drawString(font, shorten(notice, previewWidth - 4), right + 2, y + h - 54, INK, true);
        super.render(g, mouseX, mouseY, tick);
    }

    private String shorten(Component label, int available) {
        return font.width(label) <= available ? label.getString()
                : font.plainSubstrByWidth(label.getString(), available - 6) + "…";
    }

    private void drawPreview(GuiGraphics g, Hair hair) {
        var surface = HairSurface.of(hair, -1);
        double base = Math.max(7, surface.lowestTip), upper = surface.highestExtent;
        int top = y + 66, bottom = y + h - 66;
        camera.scale = Math.max(1, Math.min((previewWidth - 12) / 18., (bottom - top) / (base + upper)));
        camera.cx = right + previewWidth * .5;
        camera.cy = top + upper * camera.scale;
        var player = visit == null ? minecraft.player
                : visit.subject == null ? null : minecraft.level.getPlayerByUUID(visit.subject);
        var skin = player instanceof AbstractClientPlayer client ? client.getSkin().texture() : Mesh.DUMMY;
        boolean outer = player instanceof AbstractClientPlayer client && client.isModelPartShown(PlayerModelPart.HAT);
        g.enableScissor(right, top, right + previewWidth, bottom);
        RenderSystem.setShaderLights(new Vector3f(-.38f, -.51f, .77f).normalize(),
                new Vector3f(.45f, -.18f, .85f).normalize());
        var pose = g.pose();
        pose.pushPose();
        camera.transform(pose);
        Mesh.head(pose, g.bufferSource(), skin, outer, Mesh.FULL);
        Mesh.hair(pose, g.bufferSource(), hair, -1, 0, Mesh.FULL);
        pose.popPose();
        g.flush();
        Lighting.setupFor3DItems();
        g.disableScissor();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        orbit = button == 0 && x >= right && x < right + previewWidth
                && y >= this.y + 50 && y < this.y + h - 48;
        return orbit;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!orbit) return super.mouseDragged(x, y, button, dx, dy);
        camera.yaw += dx * .8;
        camera.pitch = Math.clamp(camera.pitch + dy * .6, -45, 80);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        orbit = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
