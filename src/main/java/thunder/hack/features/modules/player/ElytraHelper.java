package thunder.hack.features.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.combat.Aura;
import thunder.hack.setting.Setting;
import thunder.hack.utility.Timer;

public class ElytraHelper extends Module {
    private static ElytraHelper instance;

    public final Setting<Boolean> autoTakeoff = new Setting<>("AutoTakeoff", false);
    public final Setting<TakeoffMode> takeoffMode = new Setting<>("TakeoffMode", TakeoffMode.Legit, v -> autoTakeoff.getValue());
    public final Setting<Boolean> swapFirework = new Setting<>("FireworkKey", false);
    public final Setting<Boolean> legitSwap = new Setting<>("LegitSwap", false);
    public final Setting<Boolean> legitFirework = new Setting<>("LegitFirework", false);
    public final Setting<Boolean> levitationTakeoff = new Setting<>("LevitationTakeoff", false, v -> autoTakeoff.getValue());

    private final Timer fireworkTimer = new Timer();
    private int actionCooldownTicks = 0;
    private int airTicks = 0;
    private int glideTicks = 0;
    private int failedGlideAttempts = 0;
    private int jumpToggleTicks = 2;
    private boolean wasGliding = false;
    private boolean swapPressed = false;
    private boolean fireworkPressed = false;
    private int savedLastSlot = -1;

    public ElytraHelper() {
        super("ElytraHelper", Category.PLAYER);
        instance = this;
    }

    public static ElytraHelper getInstance() {
        return instance;
    }

    public int getSavedLastSlot() {
        return savedLastSlot;
    }

    public boolean isValidLastSlot(int slot) {
        return slot >= 0 && slot <= 8;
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

    public void markFireworkUsed() {
        fireworkTimer.reset();
    }

    public boolean canSwitchFromFirework() {
        if (mc.player == null) return true;
        int fwSlot = findFireworkHotbarSlot();
        if (fwSlot == -1 || mc.player.getInventory().selectedSlot != fwSlot) {
            return true;
        }
        if (!fireworkTimer.passedMs(250L)) {
            return false;
        }
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null) {
            double maxReach = ModuleManager.aura.attackRange.getValue();
            if (mc.player.distanceTo(Aura.target) <= maxReach) {
                return ModuleManager.aura.isAttackWindowActive();
            }
        }
        return true;
    }

    public void swapChestplateOrElytra() {
        if (mc.player == null || mc.interactionManager == null || actionCooldownTicks > 0) return;

        ItemStack chestStack = mc.player.getEquippedStack(EquipmentSlot.CHEST);
        boolean wearingElytra = chestStack.getItem() == Items.ELYTRA;
        int targetSlot;

        if (wearingElytra) {
            targetSlot = findItemSlot(Items.NETHERITE_CHESTPLATE);
            if (targetSlot == -1) {
                targetSlot = findItemSlot(Items.DIAMOND_CHESTPLATE);
            }
            if (targetSlot == -1) {
                targetSlot = findEmptySlot();
            }
        } else {
            targetSlot = findItemSlot(Items.ELYTRA);
        }

        if (targetSlot != -1) {
            int syncId = mc.player.currentScreenHandler.syncId;
            mc.interactionManager.clickSlot(syncId, targetSlot, 0, SlotActionType.PICKUP, mc.player);
            mc.interactionManager.clickSlot(syncId, 6, 0, SlotActionType.PICKUP, mc.player);
            if (!mc.player.currentScreenHandler.getCursorStack().isEmpty()) {
                mc.interactionManager.clickSlot(syncId, targetSlot, 0, SlotActionType.PICKUP, mc.player);
            }
            actionCooldownTicks = 5;
        }
    }

    public void useFireworkRocket() {
        if (mc.player == null || mc.interactionManager == null || mc.getNetworkHandler() == null) return;
        if (!mc.player.isFallFlying()) return;
        if (!fireworkTimer.passedMs(650L)) return;

        int hotbarSlot = findFireworkHotbarSlot();
        int prevSlot = mc.player.getInventory().selectedSlot;

        if (hotbarSlot != -1) {
            savedLastSlot = prevSlot;
            if (prevSlot != hotbarSlot) {
                mc.player.getInventory().selectedSlot = hotbarSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(hotbarSlot));
            }
            mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            mc.player.swingHand(Hand.MAIN_HAND);
            markFireworkUsed();

            if (!legitFirework.getValue() && prevSlot != hotbarSlot) {
                mc.player.getInventory().selectedSlot = prevSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(prevSlot));
            }
        } else {
            int invSlot = findItemSlot(Items.FIREWORK_ROCKET);
            if (invSlot != -1 && prevSlot >= 0 && prevSlot <= 8) {
                savedLastSlot = prevSlot;
                int syncId = mc.player.currentScreenHandler.syncId;
                mc.interactionManager.clickSlot(syncId, invSlot, prevSlot, SlotActionType.SWAP, mc.player);
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                mc.player.swingHand(Hand.MAIN_HAND);
                markFireworkUsed();
                if (!legitSwap.getValue()) {
                    mc.interactionManager.clickSlot(syncId, invSlot, prevSlot, SlotActionType.SWAP, mc.player);
                }
            }
        }
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null) return;

        if (actionCooldownTicks > 0) {
            actionCooldownTicks--;
        }

        boolean gliding = mc.player.isFallFlying();
        if (gliding) {
            glideTicks++;
        } else {
            if (wasGliding && glideTicks < 10) {
                failedGlideAttempts++;
            } else if (glideTicks >= 10) {
                failedGlideAttempts = 0;
            }
            glideTicks = 0;
        }
        wasGliding = gliding;

        if (mc.player.isOnGround()) {
            airTicks = 0;
            failedGlideAttempts = 0;
            jumpToggleTicks = 2;
        } else {
            airTicks++;
        }

        if (swapFirework.getValue() && mc.currentScreen == null && mc.getWindow() != null) {
            long handle = mc.getWindow().getHandle();
            boolean gDown = InputUtil.isKeyPressed(handle, InputUtil.GLFW_KEY_G);
            boolean rDown = InputUtil.isKeyPressed(handle, InputUtil.GLFW_KEY_R);

            if (gDown && !swapPressed) {
                swapChestplateOrElytra();
            }
            if (rDown && !fireworkPressed) {
                useFireworkRocket();
            }
            swapPressed = gDown;
            fireworkPressed = rDown;
        }

        if (autoTakeoff.getValue() && canTakeoff() && !mc.player.isOnGround() && actionCooldownTicks <= 0) {
            if (takeoffMode.getValue() == TakeoffMode.Rage) {
                startElytraPacket();
            } else if (canRetryTakeoff() && mc.options.jumpKey.isPressed() && jumpToggleTicks >= 2) {
                startElytraPacket();
                jumpToggleTicks = 0;
            } else if (jumpToggleTicks < 2) {
                jumpToggleTicks++;
            }
        }
    }

    private void startElytraPacket() {
        if (mc.player == null || mc.getNetworkHandler() == null) return;
        mc.player.startFallFlying();
        mc.getNetworkHandler().sendPacket(new ClientCommandC2SPacket(mc.player, ClientCommandC2SPacket.Mode.START_FALL_FLYING));
    }

    private boolean canRetryTakeoff() {
        if (airTicks < 1 || failedGlideAttempts >= 3 || mc.world == null || mc.player == null) return false;
        if (mc.player.isClimbing() || mc.player.isTouchingWater()) return false;
        Box belowBox = mc.player.getBoundingBox().stretch(0.0, -0.6, 0.0);
        return mc.world.isSpaceEmpty(mc.player, belowBox);
    }

    private boolean canTakeoff() {
        if (mc.player == null) return false;
        if (mc.player.isFallFlying() || mc.player.isSpectator() || mc.player.getAbilities().flying) return false;
        if (mc.player.hasVehicle() || mc.player.isClimbing() || mc.player.isTouchingWater()) return false;
        if (mc.player.hasStatusEffect(StatusEffects.LEVITATION) && !levitationTakeoff.getValue()) return false;
        ItemStack chest = mc.player.getEquippedStack(EquipmentSlot.CHEST);
        return chest.getItem() == Items.ELYTRA;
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

    private int findEmptySlot() {
        if (mc.player == null) return -1;
        int start = Math.max(0, mc.player.currentScreenHandler.slots.size() - 37);
        for (int i = start; i < mc.player.currentScreenHandler.slots.size(); i++) {
            if (mc.player.currentScreenHandler.getSlot(i).getStack().isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void onDisable() {
        swapPressed = false;
        fireworkPressed = false;
        airTicks = 0;
        glideTicks = 0;
        failedGlideAttempts = 0;
    }

    public enum TakeoffMode {
        Legit,
        Rage
    }
}
