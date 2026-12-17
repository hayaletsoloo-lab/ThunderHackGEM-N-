package thunder.hack.utility.player;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffects;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.core.manager.player.PlayerManager;
import thunder.hack.utility.math.MathUtility;

public class AuraCritController {
    private static final MinecraftClient mc = MinecraftClient.getInstance();

    private boolean jumpKeyWasPressed = false;
    private boolean preventAccidentalFlight = false;

    public void reset() {
        this.jumpKeyWasPressed = false;
        this.preventAccidentalFlight = false;
    }

    public boolean canCrit(
        int hitTicks,
        boolean pauseInInventory,
        boolean oldDelayEnabled,
        float attackCooldown,
        float currentCooldown,
        boolean smartCritEnabled,
        boolean onlySpace,
        boolean autoJump,
        boolean randomizeFallDistance,
        float critFallDistance,
        boolean aboveWater
    ) {
        if (mc.player == null) {
            return false;
        }
        if (hitTicks > 0) {
            return false;
        }
        if (pauseInInventory && Managers.PLAYER.inInventory) {
            return false;
        }
        if (currentCooldown < attackCooldown && !oldDelayEnabled) {
            return false;
        }
        if (!smartCritEnabled
            || mc.player.getAbilities().flying
            || mc.player.hasStatusEffect(StatusEffects.BLINDNESS)
            || mc.player.hasStatusEffect(StatusEffects.SLOW_FALLING)
            || PlayerManager.isInWeb()) {
            return true;
        }

        if (mc.player.isFallFlying() || ModuleManager.elytraPlus.isEnabled() || PlayerManager.ticksElytraFlying > 0) {
            return mc.player.getVelocity().y <= 0.05;
        }

        boolean mergeWithTargetStrafe = !ModuleManager.targetStrafe.isEnabled() || !ModuleManager.targetStrafe.jump.getValue();
        boolean mergeWithSpeed = !ModuleManager.speed.isEnabled() || mc.player.isOnGround();
        boolean jumpPressed = mc.options.jumpKey.isPressed();

        if (!jumpPressed && mergeWithTargetStrafe && mergeWithSpeed && !onlySpace && !autoJump) {
            return true;
        }

        if (mc.player.isInLava() || mc.player.isSubmergedInWater()) {
            return true;
        }

        if (!jumpPressed && aboveWater) {
            return true;
        }

        if (mc.player.isOnGround()) {
            return false;
        }

        float fallDist = mc.player.fallDistance;
        float minFallDist = randomizeFallDistance ? MathUtility.random(0.08f, 0.14f) : critFallDistance;
        return mc.player.getVelocity().y < 0.0 && fallDist > minFallDist;
    }

    public boolean shouldBlockDoubleJumpFlight() {
        if (mc.player == null) {
            reset();
            return false;
        }
        boolean pressed = mc.options.jumpKey.isPressed();
        boolean canMayfly = mc.player.getAbilities().mayfly && mc.player.jumpTriggerTime > 0;

        if (jumpKeyWasPressed && !pressed) {
            preventAccidentalFlight = true;
        } else if (preventAccidentalFlight && jumpKeyWasPressed && canMayfly) {
            jumpKeyWasPressed = pressed;
            return true;
        } else {
            preventAccidentalFlight = false;
        }

        jumpKeyWasPressed = pressed;
        return false;
    }
}
