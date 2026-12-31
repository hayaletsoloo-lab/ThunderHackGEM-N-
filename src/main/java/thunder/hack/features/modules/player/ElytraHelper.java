package thunder.hack.features.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.combat.Aura;
import thunder.hack.setting.Setting;
import thunder.hack.utility.Timer;

public class ElytraHelper extends Module {
    private static ElytraHelper instance;

    public final Setting<Boolean> autoFirework = new Setting<>("AutoFirework", true);
    public final Setting<Integer> fireworkDelay = new Setting<>("FireworkDelay", 650, 100, 2000, v -> autoFirework.getValue());
    public final Setting<Integer> fireworkJitter = new Setting<>("FireworkJitter", 140, 10, 300, v -> autoFirework.getValue());
    public final Setting<Boolean> legitSwap = new Setting<>("LegitSwap", false, v -> autoFirework.getValue());
    public final Setting<Boolean> onlyGliding = new Setting<>("OnlyGliding", true, v -> autoFirework.getValue());

    private final Timer fireworkTimer = new Timer();
    private long nextDelayMs = 650L;
    private int savedLastSlot = -1;

    public ElytraHelper() {
        super("ElytraHelper", Category.PLAYER);
        instance = this;
        nextDelayMs = computeNextDelayMs();
    }

    public static ElytraHelper getInstance() {
        return instance;
    }

    public int getSavedLastSlot() {
        return isValidReturnSlot(savedLastSlot) ? savedLastSlot : findValidReturnSlot();
    }

    public boolean isValidLastSlot(int slot) {
        return isValidReturnSlot(slot);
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

    public boolean canSwitchFromFirework() {
        if (mc.player == null) return true;
        int fwSlot = findFireworkHotbarSlot();
        if (fwSlot == -1 || mc.player.getInventory().selectedSlot != fwSlot) {
            return true;
        }
        return fireworkTimer.passedMs(220L);
    }

    public boolean isLegitFireworkActive() {
        if (mc.player == null || !isEnabled() || !autoFirework.getValue()) {
            return false;
        }
        if (onlyGliding.getValue() && !mc.player.isFallFlying()) {
            return false;
        }
        int fwSlot = findFireworkHotbarSlot();
        return fwSlot != -1 && (mc.player.getInventory().selectedSlot == fwSlot || !fireworkTimer.passedMs(220L));
    }

    private boolean isValidReturnSlot(int slot) {
        if (mc.player == null || slot < 0 || slot > 8) return false;
        ItemStack stack = mc.player.getInventory().getStack(slot);
        return !stack.isEmpty() && stack.getItem() != Items.FIREWORK_ROCKET;
    }

    private int findValidReturnSlot() {
        if (mc.player == null) return -1;
        if (isValidReturnSlot(savedLastSlot)) {
            return savedLastSlot;
        }
        for (int i = 0; i < 9; i++) {
            if (isValidReturnSlot(i)) {
                return i;
            }
        }
        return -1;
    }

    private void syncWeaponSlotFromCurrent() {
        if (mc.player == null) return;
        int current = mc.player.getInventory().selectedSlot;
        if (isValidReturnSlot(current)) {
            savedLastSlot = current;
        }
    }

    private long computeNextDelayMs() {
        long baseMs = fireworkDelay.getValue();
        long jitterMs = fireworkJitter.getValue();
        long offsetMs = Math.round((Math.random() * 2.0 - 1.0) * jitterMs);
        return Math.max(50L, baseMs + offsetMs);
    }

    private float getAlignedYaw() {
        if (mc.player == null) return 0.0f;
        float baseYaw = mc.player.getYaw();
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null) {
            float diff = MathHelper.wrapDegrees(ModuleManager.aura.rotationYaw - baseYaw);
            baseYaw = MathHelper.wrapDegrees(baseYaw + MathHelper.clamp(diff, -20.0f, 20.0f));
        }
        return baseYaw;
    }

    private float getAlignedPitch() {
        if (mc.player == null) return 0.0f;
        float basePitch = mc.player.getPitch();
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null) {
            float diff = ModuleManager.aura.rotationPitch - basePitch;
            basePitch = basePitch + MathHelper.clamp(diff, -12.0f, 12.0f);
        }
        return MathHelper.clamp(basePitch, -90.0f, 90.0f);
    }

    private boolean canUseFireworkNow() {
        if (mc.player == null || mc.world == null || mc.interactionManager == null || mc.getNetworkHandler() == null) {
            return false;
        }
        if (!autoFirework.getValue()) {
            return false;
        }
        if (mc.currentScreen != null || mc.player.isUsingItem()) {
            return false;
        }
        if (onlyGliding.getValue() && !mc.player.isFallFlying()) {
            return false;
        }
        if (mc.player.hasStatusEffect(StatusEffects.BLINDNESS)) {
            return false;
        }
        if (nextDelayMs <= 0L) {
            nextDelayMs = computeNextDelayMs();
        }
        return fireworkTimer.passedMs(nextDelayMs);
    }

    private void switchToHotbarSlot(int slot) {
        if (mc.player == null || mc.getNetworkHandler() == null || slot < 0 || slot > 8) return;
        if (mc.player.getInventory().selectedSlot != slot) {
            mc.player.getInventory().selectedSlot = slot;
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }
    }

    private void triggerFireworkPacket(Hand hand) {
        if (mc.player == null || mc.getNetworkHandler() == null) return;
        float yaw = getAlignedYaw();
        float pitch = getAlignedPitch();
        sendSequencedPacket(id -> new PlayerInteractItemC2SPacket(hand, id, yaw, pitch));
        mc.player.swingHand(hand);
        fireworkTimer.reset();
        nextDelayMs = computeNextDelayMs();
    }

    public void useFireworkRocket() {
        if (mc.player == null || mc.interactionManager == null || mc.getNetworkHandler() == null) return;

        syncWeaponSlotFromCurrent();
        int prevSlot = mc.player.getInventory().selectedSlot;
        int hotbarSlot = findFireworkHotbarSlot();

        if (hotbarSlot != -1) {
            switchToHotbarSlot(hotbarSlot);
            triggerFireworkPacket(Hand.MAIN_HAND);
        } else {
            int invSlot = findItemSlot(Items.FIREWORK_ROCKET);
            if (invSlot != -1 && prevSlot >= 0 && prevSlot <= 8) {
                int syncId = mc.player.currentScreenHandler.syncId;
                mc.interactionManager.clickSlot(syncId, invSlot, prevSlot, SlotActionType.SWAP, mc.player);
                triggerFireworkPacket(Hand.MAIN_HAND);
                if (!legitSwap.getValue()) {
                    mc.interactionManager.clickSlot(syncId, invSlot, prevSlot, SlotActionType.SWAP, mc.player);
                }
            }
        }
    }

    private int findItemSlot(Item item) {
        if (mc.player == null) return -1;
        for (int i = 0; i < mc.player.currentScreenHandler.slots.size(); i++) {
            ItemStack stack = mc.player.currentScreenHandler.getSlot(i).getStack();
            if (!stack.isEmpty() && stack.getItem() == item) {
                return i;
            }
        }
        return -1;
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null) return;

        syncWeaponSlotFromCurrent();

        if (canUseFireworkNow()) {
            useFireworkRocket();
        }
    }

    @Override
    public void onEnable() {
        fireworkTimer.reset();
        nextDelayMs = computeNextDelayMs();
    }
}
