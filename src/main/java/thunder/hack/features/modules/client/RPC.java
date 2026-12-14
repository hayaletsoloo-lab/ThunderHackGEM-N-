package thunder.hack.features.modules.client;

import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.AddServerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import thunder.hack.ThunderHack;
import thunder.hack.core.Managers;
import thunder.hack.features.modules.Module;
import thunder.hack.setting.Setting;
import thunder.hack.utility.Timer;
import thunder.hack.utility.discord.DiscordEventHandlers;
import thunder.hack.utility.discord.DiscordRPC;
import thunder.hack.utility.discord.DiscordRichPresence;

import java.io.*;

import static thunder.hack.features.modules.client.ClientSettings.isRu;

public final class RPC extends Module {
    public static Setting<Mode> mode = new Setting<>("Picture", Mode.Recode);
    public static Setting<Boolean> showIP = new Setting<>("ShowIP", true);
    public static Setting<sMode> smode = new Setting<>("StateMode", sMode.Stats);
    public static Setting<String> state = new Setting<>("State", "Beta? Recode? NextGen?");
    public static Setting<Boolean> nickname = new Setting<>("Nickname", true);
    public static DiscordRichPresence presence = new DiscordRichPresence();
    public static boolean started;
    private static volatile boolean rpcDisabledByNative = false;
    static String String1 = "none";
    private final Timer timer_delay = new Timer();
    private static Thread thread;
    private volatile String slov = "";
    String[] rpc_perebor_en = {"Parkour", "Reporting cheaters", "Touching grass", "Asks how to bind", "Reporting bugs", "Watching Kilab"};
    String[] rpc_perebor_ru = {"Паркурит", "Репортит читеров", "Трогает траву", "Спрашивает как забиндить", "Репортит баги", "Смотрит Флюгера"};
    int randomInt;

    public RPC() {
        super("DiscordRPC", Category.CLIENT);
    }

    private static DiscordRPC getRpcInstance() {
        if (rpcDisabledByNative) return null;
        try {
            return DiscordRPC.INSTANCE;
        } catch (Throwable t) {
            rpcDisabledByNative = true;
            return null;
        }
    }
        public static void readFile() {
        try {
            File file = new File("ThunderHackRecode/misc/RPC.txt");
            if (file.exists()) {
                try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (!line.isEmpty()) {
                            String1 = line;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static void WriteFile(String url1, String url2) {
        File file = new File("ThunderHackRecode/misc/RPC.txt");
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            file.createNewFile();
            try (BufferedWriter writer = new BufferedWriter(new FileWriter(file))) {
                writer.write(url1 + "SEPARATOR" + url2 + '\n');
            } catch (Exception ignored) {
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onDisable() {
        started = false;
        if (thread != null && !thread.isInterrupted()) {
            thread.interrupt();
        }
        thread = null;
        try {
            DiscordRPC rpc = getRpcInstance();
            if (rpc != null) {
                rpc.Discord_Shutdown();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onUpdate() {
        startRpc();
    }

    public void startRpc() {
        if (isDisabled() || started || rpcDisabledByNative || mc == null) return;

        DiscordRPC rpc = getRpcInstance();
        if (rpc == null) return;

        try {
            started = true;
            DiscordEventHandlers handlers = new DiscordEventHandlers();
            rpc.Discord_Initialize("1093053626198523935", handlers, true, "");
            presence.startTimestamp = (System.currentTimeMillis() / 1000L);
            presence.largeImageText = "v" + ThunderHack.VERSION + " [" + ThunderHack.GITHUB_HASH + "]";
            rpc.Discord_UpdatePresence(presence);

            thread = new Thread(() -> {
                while (!Thread.currentThread().isInterrupted() && !isDisabled() && !rpcDisabledByNative) {
                    try {
                        DiscordRPC activeRpc = getRpcInstance();
                        if (activeRpc == null) break;

                        activeRpc.Discord_RunCallbacks();
                        presence.details = getDetails();

                        switch (smode.getValue()) {
                            case Stats ->
                                    presence.state = "Hacks: " + Managers.MODULE.getEnabledModules().size() + " / " + Managers.MODULE.modules.size();
                            case Custom -> presence.state = state.getValue();
                            case Version -> presence.state = "v" + ThunderHack.VERSION + " for mc 1.21.1";
                        }

                        if (nickname.getValue() && mc.getSession() != null && mc.getSession().getUsername() != null) {
                            presence.smallImageText = "logged as - " + mc.getSession().getUsername();
                            presence.smallImageKey = "https://minotar.net/helm/" + mc.getSession().getUsername() + "/100.png";
                        } else {
                            presence.smallImageText = "";
                            presence.smallImageKey = "";
                        }

                        presence.button_label_1 = "Download";
                        presence.button_url_1 = "https://github.com/Pan4ur/ThunderHack-Recode/";

                        switch (mode.getValue()) {
                            case Recode -> presence.largeImageKey = "https://i.imgur.com/yY0z2Uq.gif";
                            case MegaCute ->
                                    presence.largeImageKey = "https://media1.tenor.com/images/6bcbfcc0be97d029613b54f97845bc59/tenor.gif?itemid=26823781";
                            case Custom -> {
                                readFile();
                                if (String1 != null && String1.contains("SEPARATOR")) {
                                    String[] parts = String1.split("SEPARATOR", 2);
                                    presence.largeImageKey = parts[0];
                                    if (!"none".equals(parts[1]) && !parts[1].isEmpty()) {
                                        presence.smallImageKey = parts[1];
                                    }
                                } else {
                                    presence.largeImageKey = "https://i.imgur.com/yY0z2Uq.gif";
                                }
                            }
                        }

                        activeRpc.Discord_UpdatePresence(presence);
                    } catch (Throwable t) {
                        rpcDisabledByNative = true;
                        started = false;
                        break;
                    }

                    try {
                        Thread.sleep(2000L);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }, "TH-RPC-Handler");
            thread.setDaemon(true);
            thread.start();
        } catch (Throwable t) {
            rpcDisabledByNative = true;
            started = false;
        }
    }

    private String getDetails() {
        if (mc == null) return "";
        String result = "";

        if (mc.currentScreen instanceof MultiplayerScreen || mc.currentScreen instanceof AddServerScreen || mc.currentScreen instanceof TitleScreen) {
            if (slov == null || slov.isEmpty() || timer_delay.passedMs(60 * 1000)) {
                randomInt = (int) (Math.random() * 6);
                slov = isRu() ? rpc_perebor_ru[randomInt] : rpc_perebor_en[randomInt];
                timer_delay.reset();
            }
            result = slov;
        } else if (mc.getCurrentServerEntry() != null) {
            String addr = mc.getCurrentServerEntry().address;
            result = isRu()
                    ? (showIP.getValue() ? "Играет на " + addr : "Играет на сервере")
                    : (showIP.getValue() ? "Playing on " + addr : "Playing on server");
        } else if (mc.isInSingleplayer()) {
            result = isRu() ? "Читерит в одиночке" : "SinglePlayer hacker";
        }
        return result;
    }

    public enum Mode {Custom, MegaCute, Recode}

    public enum sMode {Custom, Stats, Version}
}
