package dev.eclipse.mc;

import net.minecraft.client.Minecraft;

import java.net.InetSocketAddress;

public final class ExecutionGuard {
    private ExecutionGuard() {}

    public static boolean automationAllowed(Minecraft mc) {
        if (mc == null || mc.level == null) return false;
        if (mc.getSingleplayerServer() != null) return true;
        var server = mc.getCurrentServer();
        var connection = mc.getConnection();
        return server != null && server.isLan() && connection != null
                && connection.getConnection().getRemoteAddress() instanceof InetSocketAddress address
                && address.getAddress() != null && address.getAddress().isSiteLocalAddress();
    }

    public static String describe(Minecraft mc) {
        return automationAllowed(mc)
                ? "Singleplayer / LAN: F6 hunt is available."
                : "Public server: automated execution is disabled.";
    }
}
