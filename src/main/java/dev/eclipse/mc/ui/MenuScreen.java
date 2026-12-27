package dev.eclipse.mc.ui;

import dev.eclipse.mc.BossLearnerClient;
import dev.eclipse.mc.ExecutionGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class MenuScreen extends Screen {
    private static final int WIDE = 360, HIGH = 220, SIDE = 96;
    private static final int RED = 0xFFE0525C, CARD = 0xFF2C2C2E, PANEL = 0xF0242426, TEXT = 0xFFD6D6D8, MUTED = 0xFF8A8A8E;
    private static final String[] BONE = {
            "........##..",
            ".......####.",
            ".......#####",
            "......###.##",
            ".....###....",
            "....###.....",
            "...###......",
            "##.##.......",
            "#####.......",
            ".###........",
            "..##........"
    };

    private int page;

    public MenuScreen() { super(Component.literal("Eclipse")); }

    @Override
    public boolean isPauseScreen() { return false; }

    private int left() { return width / 2 - WIDE / 2; }

    private int top() { return height / 2 - HIGH / 2; }

    @Override
    protected void init() {
        int x = left(), y = top(), body = x + SIDE + 12;
        button(x + 8, y + 36, SIDE - 16, "Combat", () -> show(0));
        button(x + 8, y + 60, SIDE - 16, "Cave", () -> show(2));
        button(x + 8, y + 84, SIDE - 16, "Alerts", () -> show(3));
        var runner = BossLearnerClient.runner();
        if (page == 0) {
            toggle(body + 56, y + 92, 90, "Hunt", runner.playing(), () -> {
                BossLearnerClient.toggleHunt();
                if (runner.playing()) onClose();
            });
            button(body + 152, y + 92, 90, "Settings", () -> show(1));
        } else if (page == 1) {
            toggle(body + 8, y + 36, 232, "Dynamic Weapon", runner.dynamicWeapon(), runner::toggleDynamicWeapon);
            toggle(body + 8, y + 70, 232, "Use Power Orb", runner.powerOrb(), runner::togglePowerOrb);
            toggle(body + 8, y + 104, 232, "Target Highlight", BossLearnerClient.highlighting(), BossLearnerClient::toggleHighlight);
            button(body + 8, y + 138, 232, "Mark Looked-At Mob As Boss", BossLearnerClient::markBoss);
            button(body + 8, y + 182, 80, "Back", () -> show(0));
        } else if (page == 3) {
            toggle(body + 8, y + 36, 232, "Check", BossLearnerClient.checkEnabled(), BossLearnerClient::toggleCheck);
            button(body + 8, y + 70, 232, "Test Alert", BossLearnerClient::testAlert);
                    } else {
            toggle(body + 8, y + 36, 232, "Learn Cave", runner.learnCave(), runner::toggleLearnCave);
            button(body + 8, y + 70, 232, "Drop Waypoint (J)", BossLearnerClient::addWaypoint);
            button(body + 8, y + 104, 232, "Clear Waypoints", BossLearnerClient::clearWaypoints);
            button(body + 8, y + 138, 232, "Export Cave JSON", BossLearnerClient::exportCave);
        }
    }

    private void show(int next) {
        page = next;
        rebuildWidgets();
    }

    private void toggle(int x, int y, int w, String name, boolean on, Runnable action) {
        button(x, y, w, name + ": " + (on ? "\u00a7aON" : "\u00a7cOFF"), () -> {
            action.run();
            if (Minecraft.getInstance().gui.screen() == this) rebuildWidgets();
        });
    }

    private void button(int x, int y, int w, String label, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            action.run();
            if (label.contains("Waypoint") && Minecraft.getInstance().gui.screen() == this) rebuildWidgets();
        }).bounds(x, y, w, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = left(), y = top(), body = x + SIDE + 8;
        round(g, x, y, SIDE, HIGH, PANEL);
        round(g, body, y, WIDE - SIDE - 8, HIGH, PANEL);
        g.text(font, "Eclipse", x + 12, y + 14, RED);
        g.text(font, page == 2 ? "Cave" : page == 3 ? "Alerts" : "Slayers", body + 12, y + 14, 0xFFFFFFFF);
        if (page == 0) {
            round(g, body + 8, y + 32, WIDE - SIDE - 24, 90, CARD);
            round(g, body + 16, y + 42, 40, 40, PANEL);
            bone(g, body + 18, y + 46);
            g.text(font, "Pack Master Soul", body + 64, y + 44, 0xFFFFFFFF);
            g.text(font, "Hunts the cave and fights", body + 64, y + 58, MUTED);
            g.text(font, "your Sven-style slayer boss.", body + 64, y + 70, MUTED);
        } else if (page == 2) {
            g.text(font, "Waypoints: " + BossLearnerClient.waypointCount(), body + 12, y + 170, TEXT);
            g.text(font, "Walk your routes with the hunt off.", body + 12, y + 184, MUTED);
        } else if (page == 3) {
            g.text(font, "Check turns off the warnings for", body + 12, y + 104, MUTED);
            g.text(font, "username, head and inventory.", body + 12, y + 116, MUTED);
            g.text(font, "Wording lives in eclipse/warn.txt", body + 12, y + 134, MUTED);
            g.text(font, "under ping, tts and countdown.", body + 12, y + 146, MUTED);
        }
        if (!ExecutionGuard.automationAllowed(Minecraft.getInstance())) {
            g.text(font, "Singleplayer or LAN only", body + 12, y + HIGH - 14, RED);
        }
        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x + 3, y, x + w - 3, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 3, color);
        g.fill(x, y + 3, x + w, y + h - 3, color);
        g.fill(x + 1, y + h - 3, x + w - 1, y + h - 1, color);
        g.fill(x + 3, y + h - 1, x + w - 3, y + h, color);
    }

    private static void bone(GuiGraphicsExtractor g, int x, int y) {
        for (int row = 0; row < BONE.length; row++) {
            for (int col = 0; col < BONE[row].length(); col++) {
                if (BONE[row].charAt(col) == '#') {
                    g.fill(x + col * 3, y + row * 3, x + col * 3 + 3, y + row * 3 + 3, 0xFFEDE6CF);
                }
            }
        }
    }
}
