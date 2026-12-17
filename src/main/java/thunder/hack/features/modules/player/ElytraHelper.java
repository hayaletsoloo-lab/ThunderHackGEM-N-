package thunder.hack.features.modules.player;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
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
    public final Setting<Boolean> legitSwap = new Setting<>("LegitSwap", false);
    public final Setting<Boolean> legitFirework = new Setting<>("LegitFirework", false);
    public final Setting<Float> fireworkDelay = new Setting<>("FireworkDelay", 0.65f, 0.1f, 3.0f);
    public final Setting<Float> fireworkJitter = new Setting<>("FireworkJitter", 0.14f, 0.0f, 1.0f);
    public final Setting<Boolean> levitationTakeoff = new Setting<>("LevitationTakeoff", false, v -> autoTakeoff.getValue());

    private final Timer fireworkTimer = new Timer();
    private long currentFireworkDelayMs = 650L;
    private int actionCooldownTicks = 0;
    private int airTicks = 0;
    private int glideTicks = 0;
    private int failedGlideAttempts = 0;
    private int jumpToggleTicks = 2;
    private boolean wasGliding = false;
    private int savedLastSlot = -1;

    public ElytraHelper() {
        super("ElytraHelper", Category.PLAYER);
        instance = this;
        currentFireworkDelayMs = computeNextFireworkDelayMs();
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

    private boolean isValidReturnSlot(int slot) {
        if (mc.player == null || slot < 0 || slot > 8) return false;
        ItemStack stack = mc.player.getInventory().getStack(slot);
        if (stack.isEmpty()) return false;
        return stack.getItem() != Items.FIREWORK_ROCKET;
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

    private void recordCurrentWeaponSlotIfValid() {
        if (mc.player == null) return;
        int current = mc.player.getInventory().selectedSlot;
        if (isValidReturnSlot(current)) {
            savedLastSlot = current;
        }
    }

    private long computeNextFireworkDelayMs() {
        float baseSec = fireworkDelay.getValue();
        float jitterSec = fireworkJitter.getValue();
        double offsetSec = (Math.random() * 2.0 - 1.0) * jitterSec;
        float finalSec = Math.max(0.15f, (float) (baseSec + offsetSec));
        return (long) (finalSec * 1000.0f);
    }

    public void markFireworkUsed() {
        fireworkTimer.reset();
        currentFireworkDelayMs = computeNextFireworkDelayMs();
    }

    private boolean isFireworkCooldownReady() {
        if (currentFireworkDelayMs <= 0L) {
            currentFireworkDelayMs = computeNextFireworkDelayMs();
        }
        return fireworkTimer.passedMs(currentFireworkDelayMs);
    }

    private boolean hasAttackRangeToTarget() {
        if (mc.player == null || Aura.target == null || !Aura.target.isAlive() || Aura.target.isRemoved()) {
            return false;
        }
        double reach = Math.min(3.0, ModuleManager.aura != null ? ModuleManager.aura.attackRange.getValue() : 3.0);
        return mc.player.getEyePos().squaredDistanceTo(Aura.target.getBoundingBox().getCenter()) <= reach * reach;
    }

    private boolean hasRotationLockToTarget() {
        if (mc.player == null || Aura.target == null || ModuleManager.aura == null) {
            return false;
        }
        return ModuleManager.aura.isAttackWindowActive();
    }

    public boolean isLegitFireworkActive() {
        return isEnabled() && legitFirework.getValue();
    }

    public boolean canGlideCritNow() {
        if (mc.player == null) return false;
        boolean gliding = mc.player.isFallFlying();
        boolean glideOrFalling = gliding || (!mc.player.isOnGround() && (mc.player.getVelocity().y < -0.04 || mc.player.fallDistance > 0.04f));
        boolean noBlock = !mc.player.hasStatusEffect(StatusEffects.BLINDNESS) && !mc.player.isSubmergedInWater();
        return glideOrFalling && noBlock;
    }

    private float getPolarSafeYaw() {
        if (mc.player == null) return 0.0f;
        float baseYaw = mc.player.getYaw();
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null) {
            float auraYaw = ModuleManager.aura.rotationYaw;
            float diff = MathHelper.wrapDegrees(auraYaw - baseYaw);
            baseYaw = MathHelper.wrapDegrees(baseYaw + MathHelper.clamp(diff, -18.0f, 18.0f));
        }
        float yawJitter = (float) ((Math.random() * 2.0 - 1.0) * 1.4f);
        return MathHelper.wrapDegrees(baseYaw + yawJitter);
    }

    private float getPolarSafePitch() {
        if (mc.player == null) return 0.0f;
        float basePitch = mc.player.getPitch();
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null) {
            float auraPitch = ModuleManager.aura.rotationPitch;
            float diff = auraPitch - basePitch;
            basePitch = basePitch + MathHelper.clamp(diff, -10.0f, 10.0f);
        }
        float pitchJitter = (float) ((Math.random() * 2.0 - 1.0) * 0.9f);
        return MathHelper.clamp(basePitch + pitchJitter, -90.0f, 90.0f);
    }

    private void sendPolarSafeFireworkUse(Hand hand) {
        if (mc.player == null || mc.getNetworkHandler() == null) return;
        float yaw = getPolarSafeYaw();
        float pitch = getPolarSafePitch();
        sendSequencedPacket(id -> new PlayerInteractItemC2SPacket(hand, id, yaw, pitch));
        mc.player.swingHand(hand);
        markFireworkUsed();
    }

    private void switchToSlot(int slot) {
        if (mc.player == null || mc.getNetworkHandler() == null || slot < 0 || slot > 8) return;
        if (mc.player.getInventory().selectedSlot != slot) {
            mc.player.getInventory().selectedSlot = slot;
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }
    }

    public boolean canSwitchFromFirework() {
        if (mc.player == null) return true;
        int fwSlot = findFireworkHotbarSlot();
        if (fwSlot == -1 || mc.player.getInventory().selectedSlot != fwSlot) {
            return true;
        }
        if (legitFirework.getValue()) {
            return isFireworkCooldownReady() && hasAttackRangeToTarget() && hasRotationLockToTarget();
        }
        if (!fireworkTimer.passedMs(250L)) {
            return false;
        }
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null) {
            double maxReach = Math.min(3.0, ModuleManager.aura.attackRange.getValue());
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
        if (!isFireworkCooldownReady()) return;

        recordCurrentWeaponSlotIfValid();

        int hotbarSlot = findFireworkHotbarSlot();
        int prevSlot = mc.player.getInventory().selectedSlot;

        if (hotbarSlot != -1) {
            if (isValidReturnSlot(prevSlot)) {
                savedLastSlot = prevSlot;
            }
            switchToSlot(hotbarSlot);
            sendPolarSafeFireworkUse(Hand.MAIN_HAND);

            if (!legitFirework.getValue() && prevSlot != hotbarSlot && isValidReturnSlot(prevSlot)) {
                switchToSlot(prevSlot);
            }
        } else {
            int invSlot = findItemSlot(Items.FIREWORK_ROCKET);
            if (invSlot != -1 && prevSlot >= 0 && prevSlot <= 8) {
                if (isValidReturnSlot(prevSlot)) {
                    savedLastSlot = prevSlot;
                }
                int syncId = mc.player.currentScreenHandler.syncId;
                mc.interactionManager.clickSlot(syncId, invSlot, prevSlot, SlotActionType.SWAP, mc.player);
                sendPolarSafeFireworkUse(Hand.MAIN_HAND);
                if (!legitSwap.getValue()) {
                    mc.interactionManager.clickSlot(syncId, invSlot, prevSlot, SlotActionType.SWAP, mc.player);
                }
            }
        }
    }

        private void processLegitFireworkAndAttack() {
        if (mc.player == null || mc.interactionManager == null || mc.getNetworkHandler() == null) return;
        if (!legitFirework.getValue()) return;

        recordCurrentWeaponSlotIfValid();
        int fwSlot = findFireworkHotbarSlot();
        if (fwSlot == -1) return;

        int attackSlot = findValidReturnSlot();
        boolean cooldownReady = isFireworkCooldownReady();
        boolean inRange = hasAttackRangeToTarget();
        boolean rotatedToTarget = hasRotationLockToTarget();

        if (cooldownReady && mc.player.isFallFlying()) {
            switchToSlot(fwSlot);
            sendPolarSafeFireworkUse(Hand.MAIN_HAND);
            if (attackSlot != -1 && attackSlot != fwSlot) {
                switchToSlot(attackSlot);
            }
            return;
        }

        if (inRange && rotatedToTarget && Aura.target != null && ModuleManager.aura != null && ModuleManager.aura.isEnabled()) {
            if (attackSlot != -1) {
                ModuleManager.aura.executeLegitFireworkAttack(attackSlot);
            }
            return;
        }

        if (attackSlot != -1 && mc.player.getInventory().selectedSlot == fwSlot) {
            switchToSlot(attackSlot);
        }
        }
    
    

        if (cooldownReady && mc.player.isFallFlying()) {
            switchToSlot(fwSlot);
            sendPolarSafeFireworkUse(Hand.MAIN_HAND);
            if (attackSlot != -1 && attackSlot != fwSlot) {
                switchToSlot(attackSlot);
            }
            return;
        }

        if (attackSlot != -1 && mc.player.getInventory().selectedSlot == fwSlot) {
            switchToSlot(attackSlot);
        }
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null) return;

        recordCurrentWeaponSlotIfValid();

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

        if (legitFirework.getValue()) {
            processLegitFireworkAndAttack();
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
        airTicks = 0;
        glideTicks = 0;
        failedGlideAttempts = 0;
    }

    public enum TakeoffMode {
        Legit,
        Rage
    }
        }
