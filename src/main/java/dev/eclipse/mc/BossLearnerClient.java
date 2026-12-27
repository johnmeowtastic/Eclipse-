package dev.eclipse.mc;

import com.mojang.blaze3d.platform.InputConstants;
import dev.eclipse.mc.ui.MenuScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

public final class BossLearnerClient implements ClientModInitializer {
    public static final String MOD_ID = "eclipse";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);

    private static final WorldScanner SCANNER = new WorldScanner();
    private static KeyMapping openKey, huntKey, markKey, waypointKey;
    private static Summoner summoner;
    private static AreaMemory areaMemory;
    private static SecurityWatch security;
    private static Path bossFile;
    private static boolean highlight = true;

    public static Summoner runner() { return summoner; }

    public static boolean highlighting() { return highlight; }

    public static void toggleHighlight() { highlight = !highlight; }

    public static void toggleHunt() { summoner.togglePlay(Minecraft.getInstance(), SCANNER); }

    public static void testAlert() { security.test(Minecraft.getInstance()); }

    public static boolean checkEnabled() { return security.enabled(); }

    public static void toggleCheck() { security.toggle(); }

    public static void markBoss() {
        var looked = Bosses.mark(Minecraft.getInstance(), bossFile);
        if (looked != null) summoner.claim(looked);
    }

    public static void addWaypoint() {
        Minecraft mc = Minecraft.getInstance();
        if (areaMemory.addWaypoint(mc, SCANNER)) say(mc, "waypoint " + AreaMemory.WAYPOINTS.size() + " added");
    }

    public static void clearWaypoints() { areaMemory.clearWaypoints(SCANNER); }

    public static void exportCave() {
        Minecraft mc = Minecraft.getInstance();
        areaMemory.save(SCANNER);
        Path file = areaMemory.exportFile();
        if (file != null) say(mc, "cave exported to config/eclipse/caves/" + file.getFileName());
    }

    public static int waypointCount() { return AreaMemory.WAYPOINTS.size(); }

    private static void say(Minecraft mc, String text) {
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal("[Eclipse] " + text));
    }

    @Override
    public void onInitializeClient() {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("eclipse");
        summoner = new Summoner(dir.resolve("hunt.txt"));
        security = new SecurityWatch(dir.resolve("warn.txt"));
        areaMemory = new AreaMemory(dir.resolve("maps"),
                FabricLoader.getInstance().getConfigDir().resolve("eclipse").resolve("caves"));
        bossFile = dir.resolve("bosses.txt");
        Bosses.load(bossFile);

        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        openKey = key("key.eclipse.open", GLFW.GLFW_KEY_B, category);
        huntKey = key("key.eclipse.summon", GLFW.GLFW_KEY_F6, category);
        markKey = key("key.eclipse.mark", GLFW.GLFW_KEY_F10, category);
        waypointKey = key("key.eclipse.waypoint", GLFW.GLFW_KEY_J, category);

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "smooth_look"),
                (graphics, delta) -> Look.frame(Minecraft.getInstance().player));
        ChatCopy.register();
        ClientReceiveMessageEvents.GAME.register((text, overlay) -> {
            if (!overlay) summoner.chat(Minecraft.getInstance(), text.getString());
            summoner.status(text.getString());
            security.chat(text.getString(), Minecraft.getInstance());
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) ->
                security.chat(message.getString(), Minecraft.getInstance()));
        LevelRenderEvents.BEFORE_GIZMOS.register(context -> Overlay.draw(Minecraft.getInstance(), summoner));
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> areaMemory.close(SCANNER));
    }

    private static KeyMapping key(String name, int code, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping(name, InputConstants.Type.KEYSYM, code, category));
    }

    private void onTick(Minecraft mc) {
        Look.fallback(mc.player);
        while (huntKey.consumeClick()) toggleHunt();
        while (markKey.consumeClick()) markBoss();
        while (waypointKey.consumeClick()) addWaypoint();
        areaMemory.tick(mc, SCANNER, summoner.playing(), summoner.learnCave());
        summoner.area(areaMemory.key());
        summoner.tick(mc, SCANNER);
        security.tick(mc, summoner);
        while (openKey.consumeClick()) mc.gui.setScreen(new MenuScreen());
    }
}
