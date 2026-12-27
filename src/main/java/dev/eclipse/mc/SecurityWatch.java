package dev.eclipse.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class SecurityWatch {
    private final Path file;
    private String alertVoice = "{username}, possible compromise. Check your username while playing.";
    private String countdown = "Eclipse: suspicious activity detected. Stopping in {s} seconds.";
    private boolean enabled = true;

    private Pattern usernamePattern = Pattern.compile("(?!)");
    private String lastName = "";
    private float lastYaw, lastPitch;
    private ItemStack[] lastItems = new ItemStack[0];
    private int age, joinedAt = -1000;
    private boolean present;
    private int repeatsLeft, nextStepAt;

    SecurityWatch(Path file) {
        this.file = file;
    }

    private void loadIfNeeded(String name) {
        if (name.equals(lastName)) return;
        lastName = name;
        usernamePattern = Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(name) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
        if (!Files.exists(file)) {
            try {
                Files.createDirectories(file.getParent());
                Files.write(file, List.of(
                        "check: on",
                        "ping:",
                        "tts: " + alertVoice,
                        "countdown: " + countdown));
            } catch (IOException ex) {
                BossLearnerClient.LOG.warn("Could not write warn.txt", ex);
            }
        }
        try {
            for (String line : Files.readAllLines(file)) {
                String[] a = line.split(":", 2);
                if (a.length < 2) continue;
                String value = a[1].strip();
                switch (a[0].trim().toLowerCase(Locale.ROOT)) {
                    case "check" -> enabled = !value.equalsIgnoreCase("off");
                    case "tts" -> alertVoice = value;
                    case "countdown" -> countdown = value;
                    default -> {}
                }
            }
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not read warn.txt", ex);
        }
    }

    void chat(String raw, Minecraft mc) {
        if (mc.player == null || !enabled || !BossLearnerClient.runner().playing()) return;
        loadIfNeeded(mc.player.getName().getString());
        String text = raw.replaceAll("\u00a7.", "");
        String me = mc.player.getName().getString();
        if (text.contains(me) && usernamePattern.matcher(text).find()
                && !text.trim().toLowerCase(Locale.ROOT).startsWith(("<" + me).toLowerCase(Locale.ROOT))) {
            trigger(mc, false);
        }
    }

    void tick(Minecraft mc, Summoner summoner) {
        age++;
        if (mc.player == null) {
            present = false;
            lastItems = new ItemStack[0];
            return;
        }
        loadIfNeeded(mc.player.getName().getString());
        if (!enabled || !summoner.playing()) {
            present = false;
            lastItems = new ItemStack[0];
            return;
        }
        if (!present) {
            present = true;
            joinedAt = age;
            lastYaw = mc.player.getYRot();
            lastPitch = mc.player.getXRot();
        }
        boolean outOfFocus = !mc.isWindowActive();
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
        boolean turned = Math.abs(yaw - lastYaw) > 0.05f || Math.abs(pitch - lastPitch) > 0.05f;
        if (turned && !Look.active() && age - joinedAt > 20 && (outOfFocus || mc.gui.screen() != null)) {
            trigger(mc, false);
        }
        lastYaw = yaw;
        lastPitch = pitch;

        var inventory = mc.player.getInventory();
        int size = inventory.getContainerSize();
        ItemStack[] now = new ItemStack[size];
        for (int i = 0; i < size; i++) now[i] = inventory.getItem(i).copy();
        boolean skip = summoner.tookSelectAction() || mc.gui.screen() instanceof AbstractContainerScreen<?>
                || mc.options.keyUse.isDown() || mc.options.keyAttack.isDown() || age - joinedAt <= 20
                || lastItems.length != now.length;
        if (!skip) {
            for (int i = 0; i < now.length; i++) {
                if (now[i].getItem() != lastItems[i].getItem() || now[i].getCount() != lastItems[i].getCount()) {
                    BossLearnerClient.runner().panicStop(mc, "Eclipse: inventory changed unexpectedly, hunt stopped");
                    trigger(mc, true);
                    break;
                }
            }
        }
        lastItems = now;

        if (repeatsLeft > 0 && age >= nextStepAt) step(mc);
    }

    boolean enabled() {
        return enabled;
    }

    void toggle() {
        enabled = !enabled;
        try {
            Files.createDirectories(file.getParent());
            List<String> lines = Files.exists(file) ? new java.util.ArrayList<>(Files.readAllLines(file)) : new java.util.ArrayList<>();
            lines.removeIf(l -> l.split(":", 2)[0].trim().equalsIgnoreCase("check"));
            lines.add(0, "check: " + (enabled ? "on" : "off"));
            Files.write(file, lines);
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not save warn.txt", ex);
        }
    }

    void test(Minecraft mc) {
        if (mc.player != null) loadIfNeeded(mc.player.getName().getString());
        repeatsLeft = 3;
        nextStepAt = age;
        step(mc);
    }

    private void trigger(Minecraft mc, boolean force) {
        if (repeatsLeft > 0 && !force) return;
        repeatsLeft = 3;
        nextStepAt = age;
        step(mc);
    }

    private void step(Minecraft mc) {
        repeatsLeft--;
        nextStepAt = age + 100;
        if (mc.player != null) {
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                    SoundEvents.GHAST_SCREAM, SoundSource.MASTER, 1.5f, 1f, false);
        }
        beepAndSpeak(mc.player == null ? "" : mc.player.getName().getString());
        countdown(mc);
    }

    private void countdown(Minecraft mc) {
        Thread thread = new Thread(() -> {
            for (int s = 5; s >= 1; s--) {
                int left = s;
                mc.execute(() -> say(mc, countdown.replace("{s}", String.valueOf(left))));
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ignored) {
                    return;
                }
            }
        }, "eclipse-countdown");
        thread.setDaemon(true);
        thread.start();
    }

    private static void say(Minecraft mc, String text) {
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal(text));
    }

    private void beepAndSpeak(String username) {
        if (!isWindows()) return;
        String text = alertVoice.replace("{username}", username).replace("'", "''");
        run("[System.Media.SystemSounds]::Beep.Play(); Start-Sleep -Milliseconds 300; "
                + "[System.Media.SystemSounds]::Beep.Play(); Start-Sleep -Milliseconds 300; "
                + "Add-Type -AssemblyName System.Speech; "
                + "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
                + "try { $s.SelectVoice('Microsoft David Desktop') } catch {}; "
                + "$s.Speak('" + text + "');");
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    private static void run(String command) {
        try {
            new ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", command)
                    .redirectErrorStream(true).start();
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not run PowerShell", ex);
        }
    }
}
