package dev.eclipse.mc;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

final class ChatCopy {
    private static final Deque<Component> HISTORY = new ArrayDeque<>();
    private static int scroll;

    private ChatCopy() {}

    static void register() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay) add(message);
        });
        ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> add(message));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof ChatScreen)) return;
            scroll = 0;
            ScreenMouseEvents.allowMouseClick(screen).register((s, click) ->
                    click.button() != 1 || !copy(Minecraft.getInstance(), click.x(), click.y()));
            ScreenMouseEvents.allowMouseScroll(screen).register((s, x, y, horizontal, vertical) -> {
                scroll = Math.max(0, scroll + (int) (Math.max(-1, Math.min(1, vertical)) * 7));
                return true;
            });
        });
    }

    private static void add(Component message) {
        HISTORY.addFirst(message);
        if (HISTORY.size() > 200) HISTORY.removeLast();
    }

    private static boolean copy(Minecraft mc, double mouseX, double mouseY) {
        double scale = mc.options.chatScale().get();
        int width = (int) Math.floor(mc.options.chatWidth().get() * 280 + 40);
        int lineHeight = (int) (9 * (mc.options.chatLineSpacing().get() + 1));
        int visible = (int) Math.floor(mc.options.chatHeightFocused().get() * 160 + 20) / lineHeight;
        double bottom = Math.floor((mc.getWindow().getGuiScaledHeight() - 40) / scale);
        double up = bottom - mouseY / scale;
        if (up < 0 || mouseX / scale > width / scale + 12) return false;

        List<Component> lines = new ArrayList<>();
        for (Component message : HISTORY) {
            int wrapped = mc.font.split(message, (int) Math.floor(width / scale)).size();
            for (int i = 0; i < wrapped; i++) lines.add(message);
        }
        int row = (int) (up / lineHeight);
        int index = row + Math.min(scroll, Math.max(0, lines.size() - visible));
        if (row >= visible || index >= lines.size()) return false;
        mc.keyboardHandler.setClipboard(lines.get(index).getString().replaceAll("\u00a7.", ""));
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal("[Eclipse] copied"));
        return true;
    }
}
