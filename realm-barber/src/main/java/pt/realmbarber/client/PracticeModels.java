package pt.realmbarber.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import pt.realmbarber.BarberNet;

import java.util.*;

/** Only opened by explicitly sneaking at a training head. */
final class PracticeModels extends Screen {
    final UUID token;
    private int page, rows;

    private record Model(String id, Component label, ResourceLocation skin) {}

    private final List<Model> entries = new ArrayList<>();

    PracticeModels(UUID token) {
        super(WorldCut.tr("models_title"));
        this.token = token;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        entries.clear();
        entries.add(new Model("steve", Component.literal("Steve"), Mesh.DUMMY));
        var me = minecraft.player;
        entries.add(
                new Model(
                        me.getUUID().toString(),
                        WorldCut.tr("own_model", me.getGameProfile().getName()),
                        me.getSkin().texture()));
        minecraft.getConnection().getOnlinePlayers().stream()
                .filter(p -> !p.getProfile().getId().equals(me.getUUID()))
                .sorted(
                        Comparator.comparing(
                                p -> p.getProfile().getName(), String.CASE_INSENSITIVE_ORDER))
                .forEach(
                        p ->
                                entries.add(
                                        new Model(
                                                p.getProfile().getId().toString(),
                                                Component.literal(p.getProfile().getName()),
                                                p.getSkin().texture())));
        rows = Math.max(1, Math.min(7, (height - 80) / 22));
        page = Math.min(page, (entries.size() - 1) / rows);
        int top = top(), left = width / 2 - 90;
        for (int i = 0; i < rows && page * rows + i < entries.size(); i++) {
            Model m = entries.get(page * rows + i);
            addRenderableWidget(
                    Button.builder(
                                    m.label,
                                    b -> BarberNet.send(token, "model", 0, new int[0], m.id))
                            .bounds(left + 23, top + 22 * i, 157, 20)
                            .build());
        }
        int y = top + rows * 22 + 4;
        if (entries.size() > rows) {
            var prev =
                    addRenderableWidget(
                            Button.builder(
                                            Component.literal("‹"),
                                            b -> {
                                                page--;
                                                rebuildWidgets();
                                            })
                                    .bounds(left, y, 25, 18)
                                    .build());
            var next =
                    addRenderableWidget(
                            Button.builder(
                                            Component.literal("›"),
                                            b -> {
                                                page++;
                                                rebuildWidgets();
                                            })
                                    .bounds(left + 155, y, 25, 18)
                                    .build());
            prev.active = page > 0;
            next.active = (page + 1) * rows < entries.size();
        }
        addRenderableWidget(
                Button.builder(WorldCut.tr("cancel"), b -> onClose())
                        .bounds(width / 2 - 49, y, 98, 18)
                        .build());
    }

    private int top() {
        return Math.max(29, (height - rows * 22) / 2 - 7);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float t) {
        super.render(g, x, y, t);
        g.drawCenteredString(font, title, width / 2, top() - 18, 0xffffffff);
        for (int i = 0; i < rows && page * rows + i < entries.size(); i++)
            PlayerFaceRenderer.draw(
                    g,
                    entries.get(page * rows + i).skin,
                    width / 2 - 90,
                    top() + i * 22 + 1,
                    18,
                    true,
                    false);
    }

    @Override
    public void onClose() {
        BarberNet.send(token, "cancel", 0, new int[0], "");
        super.onClose();
    }
}
