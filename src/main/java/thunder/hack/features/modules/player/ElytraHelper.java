package thunder.hack.features.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.combat.Aura;
import thunder.hack.injection.accesors.IClientWorldMixin;
import thunder.hack.setting.Setting;
import thunder.hack.utility.Timer;
import thunder.hack.utility.math.MathUtility;
import thunder.hack.utility.player.PlayerUtility;

public class ElytraHelper extends Module {
    public final Setting<Boolean> autoFirework = new Setting<>("AutoFirework", true);
    public final Setting<FireworkMode> fireworkMode = new Setting<>("FireworkMode", FireworkMode.Legit);
    public final Setting<Integer> fireworkDelay = new Setting<>("FireworkDelay", 800, 150, 3500);
    public final Setting<Integer> delayJitter = new Setting<>("DelayJitter", 100, 0, 1000);
    public final Setting<Boolean> delay = new Setting<>("Delay", true);
    public final Setting<Integer> legitReturnTicks = new Setting<>("LegitReturnTicks", 1, 0, 10, v -> false);
    public final Setting<Boolean> swing = new Setting<>("Swing", true);

    public enum FireworkMode {
        Legit,
        Silent
    }

    private static ElytraHelper INSTANCE;
    private final Timer fireworkTimer = new Timer();
    private long nextDelayMs = 800L;
    private int lastWeaponSlot = -1;

    public ElytraHelper() {
        super("ElytraHelper", Category.PLAYER);
        INSTANCE = this;
    }

    public static ElytraHelper getInstance() {
        if (INSTANCE == null) INSTANCE = new ElytraHelper();
        return INSTANCE;
    }

    public String getFireWorkMode() {
        return fireworkMode.getValue().name();
    }

    public boolean isSwingEnabled() {
        return swing.getValue();
    }

    public int getSavedLastSlot() {
        return lastWeaponSlot;
    }

    public boolean isValidLastSlot(int slot) {
        if (mc.player == null || slot < 0 || slot > 8) return false;
        ItemStack s = mc.player.getInventory().getStack(slot);
        return s != null && !s.isEmpty() && s.getItem() != Items.FIREWORK_ROCKET;
    }

    public void updateLastSlotIfValid(int slot) {
        if (isValidLastSlot(slot)) lastWeaponSlot = slot;
    }

    public int findFireworkHotbarSlot() {
        if (mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getStack(i);
            if (s != null && !s.isEmpty() && s.getItem() == Items.FIREWORK_ROCKET) return i;
        }
        return -1;
    }

    public boolean isFireworkOnCooldown() {
        if (mc.player == null) return false;
        return mc.player.getItemCooldownManager().isCoolingDown(Items.FIREWORK_ROCKET)
                || !fireworkTimer.passedMs(nextDelayMs);
    }

    // 1) Fişek cooldown bitmiş olmalı
    // 2) Aura hedefe bakmalı
    // 3) Hedef 3 blok içinde olmalı
    public boolean canSwitchFromFirework() {
        if (mc.player == null || ModuleManager.aura == null || !ModuleManager.aura.isEnabled() || Aura.target == null) {
            return false;
        }
        if (isFireworkOnCooldown()) return false;

        Vec3d targetCenter = Aura.target.getBoundingBox().getCenter();
        if (PlayerUtility.squaredDistanceFromEyes(targetCenter) > 9.0) return false;

        Vec3d aim = Vec3d.fromPolar(ModuleManager.aura.rotationPitch, ModuleManager.aura.rotationYaw).normalize();
        Vec3d dir = targetCenter.subtract(mc.player.getEyePos()).normalize();
        return aim.dotProduct(dir) >= 0.94;
    }

    private long rollDelay() {
        long base = Math.max(50L, fireworkDelay.getValue().longValue());
        if (!delay.getValue() || delayJitter.getValue() <= 0) return base;
        float j = MathUtility.random(-delayJitter.getValue().floatValue(), delayJitter.getValue().floatValue());
        return Math.max(50L, base + Math.round(j));
    }

    private void selectSlot(int slot) {
        if (mc.player == null || mc.getNetworkHandler() == null || slot < 0 || slot > 8) return;
        if (mc.player.getInventory().selectedSlot != slot) {
            mc.player.getInventory().selectedSlot = slot;
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }
    }

    @Override
    public void onEnable() {
        fireworkTimer.reset();
        nextDelayMs = rollDelay();
        if (mc.player != null) updateLastSlotIfValid(mc.player.getInventory().selectedSlot);
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent e) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return;

        int slot = mc.player.getInventory().selectedSlot;
        updateLastSlotIfValid(slot);

        // Aura aktifken fişek basma akışını Aura'nın 3 şartına bırak
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled()) return;

        if (autoFirework.getValue() && mc.player.isFallFlying()) {
            useFirework();
        }
    }

    public void useFirework() {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) return;
        if (!mc.player.isFallFlying() || isFireworkOnCooldown()) return;

        int fwSlot = findFireworkHotbarSlot();
        if (fwSlot == -1) return;

        int oldSlot = mc.player.getInventory().selectedSlot;
        updateLastSlotIfValid(oldSlot);

        if (fireworkMode.getValue() == FireworkMode.Legit) {
            selectSlot(fwSlot);
            if (mc.interactionManager != null) mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            if (swing.getValue()) mc.player.swingHand(Hand.MAIN_HAND);
            if (isValidLastSlot(lastWeaponSlot)) selectSlot(lastWeaponSlot);
        } else {
            int keepSlot = isValidLastSlot(oldSlot) ? oldSlot : (isValidLastSlot(lastWeaponSlot) ? lastWeaponSlot : oldSlot);
            if (fwSlot != keepSlot) mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(fwSlot));
            try (PendingUpdateManager pum = ((IClientWorldMixin) mc.world).getPendingUpdateManager().incrementSequence()) {
                mc.getNetworkHandler().sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, pum.getSequence(), mc.player.getYaw(), mc.player.getPitch()));
            }
            if (swing.getValue()) mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
            if (fwSlot != keepSlot && keepSlot >= 0 && keepSlot <= 8) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(keepSlot));
            }
        }

        fireworkTimer.reset();
        nextDelayMs = rollDelay();
    }
}
