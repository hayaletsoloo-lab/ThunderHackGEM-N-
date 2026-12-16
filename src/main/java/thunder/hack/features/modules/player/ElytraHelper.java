package thunder.hack.features.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.combat.Aura;
import thunder.hack.features.modules.movement.ElytraTarget;
import thunder.hack.injection.accesors.IClientWorldMixin;
import thunder.hack.setting.Setting;
import thunder.hack.utility.Timer;
import thunder.hack.utility.player.InventoryUtility;

public class ElytraHelper extends Module {
    public final Setting<FireworkMode> fireworkMode = new Setting<>("FireworkMode", FireworkMode.Legit);
    public final Setting<Boolean> keepFireworkSlot = new Setting<>("KeepFireworkSlot", true);
    public final Setting<Boolean> autoFirework = new Setting<>("AutoFirework", true);
    public final Setting<Boolean> swing = new Setting<>("Swing", true);
    public final Setting<Boolean> autoTakeOff = new Setting<>("AutoTakeOff", false);
    public final Setting<Boolean> fireWorkOnStart = new Setting<>("FireworkOnStart", true, v -> autoTakeOff.getValue());
    public final Setting<Integer> fireworkDelay = new Setting<>("FireworkDelay", 1100, 200, 3000);
    public final Setting<Integer> legitReturnTicks = new Setting<>("LegitReturnTicks", 1, 0, 10, v -> fireworkMode.getValue() == FireworkMode.Legit);
    public final Setting<Boolean> autoSwapElytra = new Setting<>("AutoSwapElytra", false);

    public enum FireworkMode {
        Legit, Silent
    }

    private static ElytraHelper INSTANCE;
    private final Timer fireworkTimer = new Timer();
    private int pendingReturnSlot = -1;
    private int returnTickCounter = 0;
    private int savedLastSlot = -1;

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

    public int getSavedLastSlot() {
        return savedLastSlot;
    }

    public void updateLastSlotIfValid(int slot) {
        int fwSlot = findFireworkHotbarSlot();
        if (slot >= 0 && slot <= 8 && slot != fwSlot) {
            savedLastSlot = slot;
        }
    }

    public int findFireworkHotbarSlot() {
        if (mc.player == null) return -1;
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.FIREWORK_ROCKET) {
                return i;
            }
        }
        return -1;
    }

    public void selectFireworkSlotNow() {
        if (mc.player == null || mc.getNetworkHandler() == null) return;
        int fireworkSlot = findFireworkHotbarSlot();
        if (fireworkSlot != -1 && mc.player.getInventory().selectedSlot != fireworkSlot) {
            mc.player.getInventory().selectedSlot = fireworkSlot;
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(fireworkSlot));
        }
    }

    public void markFireworkUsed() {
        fireworkTimer.reset();
    }

    @Override
    public void onEnable() {
        fireworkTimer.reset();
        pendingReturnSlot = -1;
        returnTickCounter = 0;
        if (mc.player != null) {
            int current = mc.player.getInventory().selectedSlot;
            if (current != findFireworkHotbarSlot()) {
                savedLastSlot = current;
            }
        }
    }

    @Override
    public void onDisable() {
        pendingReturnSlot = -1;
        returnTickCounter = 0;
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null) {
            return;
        }

        updateLastSlotIfValid(mc.player.getInventory().selectedSlot);

        if (pendingReturnSlot != -1) {
            if (returnTickCounter > 0) {
                returnTickCounter--;
            } else {
                int targetSlot = pendingReturnSlot;
                pendingReturnSlot = -1;
                if (mc.player.getInventory().selectedSlot != targetSlot) {
                    mc.player.getInventory().selectedSlot = targetSlot;
                    if (mc.getNetworkHandler() != null) {
                        mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(targetSlot));
                    }
                }
            }
        }

        if (autoSwapElytra.getValue() && !isWearingElytra()) {
            swapChestplateAndElytra();
        }

        if (autoTakeOff.getValue() && !mc.player.isOnGround() && !mc.player.isFallFlying() && isWearingElytra()) {
            if (mc.player.getVelocity().y < 0.0 && mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
                if (fireWorkOnStart.getValue()) {
                    useFirework(false);
                }
            }
        }

        boolean elytraTargetControlling = ModuleManager.elytraTarget != null
                && ModuleManager.elytraTarget.isEnabled()
                && ElytraTarget.target != null;

        if (autoFirework.getValue() && mc.player.isFallFlying() && !elytraTargetControlling && pendingReturnSlot == -1) {
            useFirework(true);
        }

        boolean auraAttackingNow = ModuleManager.aura != null
                && ModuleManager.aura.isEnabled()
                && ModuleManager.aura.isAttackWindowActive();

        if (keepFireworkSlot.getValue() && mc.player.isFallFlying() && pendingReturnSlot == -1 && !auraAttackingNow) {
            selectFireworkSlotNow();
        }
    }

    public void useFirework(boolean respectDelay) {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null) {
            return;
        }
        if (!mc.player.isFallFlying()) {
            return;
        }
        if (respectDelay && !fireworkTimer.passedMs(fireworkDelay.getValue())) {
            return;
        }

        int fireworkSlot = findFireworkHotbarSlot();
        if (fireworkSlot == -1) {
            return;
        }

        int oldSlot = mc.player.getInventory().selectedSlot;
        updateLastSlotIfValid(oldSlot);
        boolean legit = "Legit".equalsIgnoreCase(getFireWorkMode());

        if (legit) {
            if (oldSlot != fireworkSlot) {
                mc.player.getInventory().selectedSlot = fireworkSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(fireworkSlot));
            }
            if (mc.interactionManager != null) {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            }
            if (isSwingEnabled()) {
                mc.player.swingHand(Hand.MAIN_HAND);
            }
            if (keepFireworkSlot.getValue()) {
                pendingReturnSlot = fireworkSlot;
                returnTickCounter = 0;
            } else if (oldSlot != fireworkSlot) {
                int delayTicks = legitReturnTicks.getValue();
                if (delayTicks <= 0) {
                    mc.player.getInventory().selectedSlot = oldSlot;
                    mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
                } else {
                    pendingReturnSlot = oldSlot;
                    returnTickCounter = delayTicks;
                }
            }
        } else {
            if (oldSlot != fireworkSlot) {
                mc.player.getInventory().selectedSlot = fireworkSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(fireworkSlot));
            }
            try (PendingUpdateManager pendingUpdateManager = ((IClientWorldMixin) mc.world).getPendingUpdateManager().incrementSequence()) {
                int sequence = pendingUpdateManager.getSequence();
                mc.getNetworkHandler().sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, sequence, mc.player.getYaw(), mc.player.getPitch()));
            }
            if (isSwingEnabled()) {
                mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
            }
            int returnSlot = keepFireworkSlot.getValue() ? fireworkSlot : oldSlot;
            if (mc.player.getInventory().selectedSlot != returnSlot) {
                mc.player.getInventory().selectedSlot = returnSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(returnSlot));
            }
        }

        fireworkTimer.reset();
    }

    private boolean isWearingElytra() {
        if (mc.player == null) return false;
        ItemStack chest = mc.player.getEquippedStack(EquipmentSlot.CHEST);
        return chest != null && chest.getItem() == Items.ELYTRA && chest.getDamage() < chest.getMaxDamage() - 1;
    }

    private void swapChestplateAndElytra() {
        if (mc.player == null || mc.interactionManager == null) return;
        int elytraSlot = InventoryUtility.getElytra();
        if (elytraSlot < 0) return;

        int containerSlot = elytraSlot < 9 ? elytraSlot + 36 : elytraSlot;
        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, containerSlot, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, 6, 0, SlotActionType.PICKUP, mc.player);
        mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, containerSlot, 0, SlotActionType.PICKUP, mc.player);
    }
}
