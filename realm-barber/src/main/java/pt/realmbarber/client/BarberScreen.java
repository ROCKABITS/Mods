package pt.realmbarber.client;

import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;

import org.lwjgl.glfw.GLFW;

import pt.realmbarber.*;

import java.util.*;

public final class BarberScreen extends Screen {
    public final UUID token;
    private UUID subject;
    private String mode, other = "", request = "", assistant = "";
    private Hair hair, original;
    private boolean hasHair, existing, before, orbit;
    private HaircutPrice price;
    private boolean walletAvailable, useWallet;
    private final HeadView camera = new HeadView();
    private EditBox note;

    BarberScreen(CompoundTag d) {
        super(tr("title"));
        token = d.getUUID("Session");
        assign(d);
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
        assistant = d.getString("Assistant");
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
        orbit = false;
        error = Component.empty();
        rebuildWidgets();
    }

    void updateMirror(CompoundTag data) {
        if (!mode.equals("mirror")) return;
        hasHair = data.contains("Hair", net.minecraft.nbt.Tag.TAG_COMPOUND);
        hair = Hair.load(data.getCompound("Hair"));
    }

    private Component error = Component.empty();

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
                    case "review" -> "approve";
                    case "mirror" -> "done";
                    default -> "";
                };
        if (!primary.isEmpty())
            addRenderableWidget(
                    Button.builder(tr(primary), b -> primary())
                            .bounds(width - w - 6, height - 22, w, 17)
                            .build());
        if (mode.equals("mirror"))
            addRenderableWidget(Button.builder(tr("library.title"),
                            b -> minecraft.setScreen(new LibraryScreen(this, token, null)))
                    .bounds(6, height - 22, Math.min(115, width / 2 - 8), 17).build());
        else
            addRenderableWidget(
                    Button.builder(tr("cancel"), b -> onClose())
                            .bounds(6, height - 22, Math.min(72, w), 17)
                            .build());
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
            case "review" -> send("approve", 0);
            case "mirror" -> onClose();
        }
    }

    private void camera() {
        camera.cx = width * .5;
        camera.cy = height * .47;
        var surface = HairSurface.of(before ? original : hair, -1);
        double bottom = Math.max(6, surface.lowestTip), extraTop = surface.highestExtent - 8;
        camera.scale = Math.max(1, Math.min(width / 19.0, (height - 72) / (bottom + 7 + extraTop)));
        camera.cy -= (bottom - 6 - extraTop) * camera.scale * .5;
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
            Mesh.hair(pose, g.bufferSource(), before ? original : hair, -1, 0, Mesh.FULL);
        pose.popPose();
        g.flush();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        // Draw controls above the meshes in GUI depth.
        pose.pushPose();
        pose.translate(0, 0, 440);
        g.fill(0, 0, width, 26, 0xdf172421);
        g.fill(0, height - (booking() ? 68 : 33), width, height, 0xde172421);
        Component top =
                switch (mode) {
                    case "quote" -> tr("quote", other);
                    case "invite" -> tr("invite", other, price.display());
                    case "watch" -> tr("watch", other);
                    case "wait" -> tr("wait", other);
                    case "review" -> tr("review", price.display());
                    default -> tr("mirror");
                };
        g.drawCenteredString(font, top, width / 2, 9, 0xffefe6d4);
        if (booking()) {
            g.drawCenteredString(font, quoteLabel(), width / 2, height - 64, 0xffece5cd);
        } else if ((mode.equals("review") || mode.equals("watch")) && error.getString().isEmpty())
            g.drawCenteredString(font, tr("compare"), width / 2, 28, 0xffffffff);
        if (!error.getString().isEmpty())
            g.drawCenteredString(font, error, width / 2, 28, 0xffffc490);
        if (!assistant.isEmpty() && (mode.equals("watch") || mode.equals("review")))
            g.drawCenteredString(font, tr("assist_crew", other, assistant), width / 2, 41, 0xffefe6d4);
        super.render(g, mx, my, partial);
        pose.popPose();
    }

    @Override
    public boolean mouseClicked(double x, double y, int btn) {
        if (super.mouseClicked(x, y, btn)) return true;
        orbit = !booking() && (btn == 0 || btn == 2);
        return orbit;
    }

    @Override
    public boolean mouseDragged(double x, double y, int btn, double dx, double dy) {
        if (!orbit) return super.mouseDragged(x, y, btn, dx, dy);
        camera.yaw += dx * .85;
        camera.pitch = Math.clamp(camera.pitch + dy * .55, -18, 76);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int btn) {
        orbit = false;
        return super.mouseReleased(x, y, btn);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (note != null && note.isFocused()) return super.keyPressed(key, scan, modifiers);
        if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT) {
            camera.yaw += key == GLFW.GLFW_KEY_LEFT ? -15 : 15;
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            camera.pitch = Math.clamp(camera.pitch + (key == GLFW.GLFW_KEY_UP ? 10 : -10), -18, 76);
            return true;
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
