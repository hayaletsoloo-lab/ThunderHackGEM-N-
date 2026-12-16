package thunder.hack.features.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.injection.accesors.IClientWorldMixin;
import thunder.hack.setting.Setting;
import thunder.hack.utility.Timer;
import thunder.hack.utility.math.MathUtility;

public class ElytraHelper extends Module {
    public final Setting<Boolean> autoFirework = new Setting<>("AutoFirework", true);
    public final Setting<FireworkMode> fireworkMode = new Setting<>("FireworkMode", FireworkMode.Legit);
    public final Setting<Integer> fireworkDelay = new Setting<>("FireworkDelay", 1100, 150, 3500);
    public final Setting<Integer> delayJitter = new Setting<>("DelayJitter", 150, 0, 1000);
    public final Setting<Boolean> delay = new Setting<>("Delay", true);
    public final Setting<Integer> legitReturnTicks = new Setting<>("LegitReturnTicks", 1, 0, 10);
    public final Setting<Boolean> keepFireworkSlot = new Setting<>("KeepFireworkSlot", true);
    public final Setting<Boolean> swing = new Setting<>("Swing", true);

    public enum FireworkMode {
        Legit,
        Silent
    }

    private static ElytraHelper INSTANCE;
    private final Timer fireworkTimer = new Timer();
    private long nextEffectiveDelayMs = 1100L;
    private int pendingReturnSlot = -1;
    private int returnTickCounter = 0;
    private int savedLastSlot = -1;
    private boolean combatSwapActive = false;

    public ElytraHelper() {
        super("ElytraHelper", Category.PLAYER);
        INSTANCE = this;
    }

    public static ElytraHelper getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new ElytraHelper();
        }
        return INSTANCE;
    }

    public String getFireWorkMode() {
        return fireworkMode.getValue().name();
    }

    public boolean isSwingEnabled() {
        return swing.getValue();
    }

    public void markFireworkUsed() {
        fireworkTimer.reset();
        nextEffectiveDelayMs = computeBypassDelayMs();
    }

    public int getSavedLastSlot() {
        return savedLastSlot;
    }

    public boolean isValidLastSlot(int slot) {
        if (mc.player == null || slot < 0 || slot > 8) {
            return false;
        }
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.getItem() != Items.FIREWORK_ROCKET;
    }

    public void updateLastSlotIfValid(int slot) {
        if (isValidLastSlot(slot)) {
            savedLastSlot = slot;
        }
    }

    public int findFireworkHotbarSlot() {
        if (mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack != null && !stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET) {
                return i;
            }
        }
        return -1;
    }

    private long computeBypassDelayMs() {
        long base = Math.max(50L, fireworkDelay.getValue().longValue());
        if (!delay.getValue() || delayJitter.getValue() <= 0) {
            return base;
        }
        float jitter = MathUtility.random(-delayJitter.getValue().floatValue(), delayJitter.getValue().floatValue());
        return Math.max(50L, base + Math.round(jitter));
    }

    private boolean isCombatReadyForWeaponSwap() {
        if (ModuleManager.aura == null || !ModuleManager.aura.isEnabled()) {
            return false;
        }
        return ModuleManager.aura.isAttackWindowActive();
    }

    private boolean isCritWindowLikelyBlocked() {
        if (mc.player == null) return false;
        float attackProgress = mc.player.getAttackCooldownProgress(0.5f);
        return attackProgress > 0.85f && !mc.player.isOnGround() && mc.player.fallDistance > 0.0f;
    }

    @Override
    public void onEnable() {
        fireworkTimer.reset();
        pendingReturnSlot = -1;
        returnTickCounter = 0;
        combatSwapActive = false;
        nextEffectiveDelayMs = computeBypassDelayMs();
        if (mc.player != null) {
            updateLastSlotIfValid(mc.player.getInventory().selectedSlot);
        }
    }

    @Override
    public void onDisable() {
        pendingReturnSlot = -1;
        returnTickCounter = 0;
        combatSwapActive = false;
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) {
            return;
        }

        int currentSlot = mc.player.getInventory().selectedSlot;
        updateLastSlotIfValid(currentSlot);

        boolean combatWindow = isCombatReadyForWeaponSwap();

        if (fireworkMode.getValue() == FireworkMode.Legit && combatWindow) {
            pendingReturnSlot = -1;
            returnTickCounter = 0;
            if (isValidLastSlot(savedLastSlot) && mc.player.getInventory().selectedSlot != savedLastSlot) {
                mc.player.getInventory().selectedSlot = savedLastSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(savedLastSlot));
                combatSwapActive = true;
            }
            return;
        } else if (combatSwapActive && !combatWindow) {
            combatSwapActive = false;
        }

        if (pendingReturnSlot != -1) {
            if (combatWindow) {
                return;
            }
            if (returnTickCounter > 0) {
                returnTickCounter--;
            } else {
                int targetSlot = pendingReturnSlot;
                pendingReturnSlot = -1;
                if (isValidLastSlot(targetSlot) && mc.player.getInventory().selectedSlot != targetSlot) {
                    mc.player.getInventory().selectedSlot = targetSlot;
                    mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(targetSlot));
                }
            }
        }

        if (autoFirework.getValue() && mc.player.isFallFlying() && pendingReturnSlot == -1 && !combatWindow) {
            useFirework();
        }
    }

    public void useFirework() {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) {
            return;
        }
        if (!mc.player.isFallFlying()) {
            return;
        }
        if (isCombatReadyForWeaponSwap()) {
            return;
        }
        if (fireworkMode.getValue() == FireworkMode.Silent && isCritWindowLikelyBlocked()) {
            return;
        }
        if (!fireworkTimer.passedMs(nextEffectiveDelayMs)) {
            return;
        }

        int fireworkSlot = findFireworkHotbarSlot();
        if (fireworkSlot == -1) {
            return;
        }

        int oldSlot = mc.player.getInventory().selectedSlot;
        updateLastSlotIfValid(oldSlot);

        if (fireworkMode.getValue() == FireworkMode.Legit) {
            if (oldSlot != fireworkSlot) {
                mc.player.getInventory().selectedSlot = fireworkSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(fireworkSlot));
            }
            if (mc.interactionManager != null) {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            }
            if (swing.getValue()) {
                mc.player.swingHand(Hand.MAIN_HAND);
            }

            int configuredTicks = Math.max(1, legitReturnTicks.getValue());
            if (isValidLastSlot(savedLastSlot) && mc.player.getInventory().selectedSlot != savedLastSlot) {
                pendingReturnSlot = savedLastSlot;
                returnTickCounter = delay.getValue() ? Math.max(1, Math.round(MathUtility.random(1.0f, (float) configuredTicks))) : configuredTicks;
            } else if (isValidLastSlot(oldSlot) && mc.player.getInventory().selectedSlot != oldSlot) {
                pendingReturnSlot = oldSlot;
                returnTickCounter = delay.getValue() ? Math.max(1, Math.round(MathUtility.random(1.0f, (float) configuredTicks))) : configuredTicks;
            }
        } else {
            int syncSlot = isValidLastSlot(oldSlot) ? oldSlot : (isValidLastSlot(savedLastSlot) ? savedLastSlot : oldSlot);
            if (fireworkSlot != syncSlot) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(fireworkSlot));
            }
            try (PendingUpdateManager pendingUpdateManager = ((IClientWorldMixin) mc.world).getPendingUpdateManager().incrementSequence()) {
                int sequence = pendingUpdateManager.getSequence();
                mc.getNetworkHandler().sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, sequence, mc.player.getYaw(), mc.player.getPitch()));
            }
            if (swing.getValue()) {
                mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
            }
            if (fireworkSlot != syncSlot && syncSlot >= 0 && syncSlot <= 8) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(syncSlot));
            }
        }

        markFireworkUsed();
    }
}
