package thunder.hack.utility.math;

import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec2f;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.ThreadLocalRandom;

public class AuraAimController {
    private static final float MIN_PITCH = -89.9F;
    private static final float MAX_PITCH = 89.9F;
    private static final float MIN_RETURN_SPEED = 20.0F;
    private static final float RETURN_RANDOM_MIN = 4.0F;
    private static final float RETURN_RANDOM_MAX = 10.0F;

    private final AimDrift aimDrift;

    private float frameDelta = 1.0F;
    private int lastRaycastTick = Integer.MIN_VALUE;
    private boolean lastRaycastResult = false;
    private Vec3d currentAimPoint = Vec3d.ZERO;

    public enum UpdateMode {
        RENDER,
        HIGH_FPS,
        TICK,
        FIXED_60
    }

    public record AimFrame(
        LivingEntity target,
        Vec3d aimPoint,
        float currentYaw,
        float currentPitch,
        float targetYaw,
        float targetPitch,
        float yawDelta,
        float pitchDelta,
        boolean gliding,
        boolean rayTraceHit,
        boolean snap,
        Box targetBox,
        float phaseAngle,
        float frameDelta,
        float defaultReturnSpeed,
        UpdateMode mode
    ) {
    }

    public record AimOutput(
        float yaw,
        float pitch,
        float yawSpeed,
        float pitchSpeed,
        boolean snap
    ) {
        public static AimOutput passThrough(float yaw, float pitch, float speed) {
            return new AimOutput(yaw, pitch, speed, speed, false);
        }
    }

    public AuraAimController() {
        this.aimDrift = new AimDrift();
    }

    public AuraAimController(AimDrift aimDrift) {
        this.aimDrift = aimDrift != null ? aimDrift : new AimDrift();
    }

    public AimDrift getAimDrift() {
        return this.aimDrift;
    }

    public Vec3d getCurrentAimPoint() {
        return this.currentAimPoint;
    }

    public void reset() {
        this.frameDelta = 1.0F;
        this.lastRaycastTick = Integer.MIN_VALUE;
        this.lastRaycastResult = false;
        this.currentAimPoint = Vec3d.ZERO;
        this.aimDrift.reset();
    }

    public float updateFrameDelta(float rawDeltaTicks) {
        float clamped = Float.isFinite(rawDeltaTicks) ? MathHelper.clamp(rawDeltaTicks, 0.05F, 2.0F) : 1.0F;
        this.frameDelta = MathHelper.lerp(0.35F, this.frameDelta, clamped);
        return this.frameDelta;
    }

    public boolean checkLineOfSight(
        int currentTick,
        float yaw,
        float pitch,
        double maxReach,
        LivingEntity target,
        boolean ignoreWalls,
        Box targetBox,
        LineOfSightPredicate predicate
    ) {
        if (target == null || predicate == null) {
            return false;
        }
        if (currentTick != this.lastRaycastTick) {
            this.lastRaycastTick = currentTick;
            this.lastRaycastResult = predicate.test(yaw, pitch, maxReach, target, ignoreWalls, targetBox);
        }
        return this.lastRaycastResult;
    }

    public AimFrame buildAimFrame(
        LivingEntity target,
        Vec3d eyePos,
        float currentYaw,
        float currentPitch,
        Vec2f targetViewAngles,
        double gravity,
        boolean playerGliding,
        boolean elytraTargetActive,
        boolean elytraChaseActive,
        Vec3d resolvePoint,
        boolean isSwinging,
        float driftSpread,
        float driftStep,
        float elytraLeadDistance,
        boolean snap,
        boolean rayTraceHit,
        UpdateMode mode
    ) {
        if (target == null || eyePos == null) {
            this.currentAimPoint = Vec3d.ZERO;
            return null;
        }

        this.aimDrift.selectMode(target, playerGliding, elytraTargetActive, elytraChaseActive, resolvePoint);
        if (elytraChaseActive && targetViewAngles != null) {
            this.aimDrift.updatePredictedPoint(target, targetViewAngles, gravity, elytraLeadDistance);
        }

        Vec3d fallback = target.getPos().add(0.0, target.getHeight() * 0.5, 0.0);
        Vec3d aimPoint = this.aimDrift.update(target, driftSpread, driftStep, fallback);
        if (aimPoint == null) {
            aimPoint = fallback;
        }
        this.currentAimPoint = aimPoint;

        Vec3d delta = aimPoint.subtract(eyePos);
        double horiz = Math.hypot(delta.x, delta.z);
        float rawYaw = (float) MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
        float rawPitch = MathHelper.clamp(
            (float) MathHelper.wrapDegrees(Math.toDegrees(-Math.atan2(delta.y, horiz))),
            MIN_PITCH,
            MAX_PITCH
        );

        float yawDelta = MathHelper.clamp((float) MathHelper.wrapDegrees(rawYaw - currentYaw), -180.0F, 180.0F);
        float pitchDelta = MathHelper.clamp((float) MathHelper.wrapDegrees(rawPitch - currentPitch), -90.0F, 90.0F);

        float randomReturn = ThreadLocalRandom.current().nextFloat(RETURN_RANDOM_MIN, RETURN_RANDOM_MAX);
        float defaultReturnSpeed = (MIN_RETURN_SPEED + randomReturn) * this.frameDelta;
        float phaseAngle = (float) ((System.currentTimeMillis() % 300L) / 300.0 * Math.PI * 2.0);

        return new AimFrame(
            target,
            aimPoint,
            currentYaw,
            currentPitch,
            rawYaw,
            rawPitch,
            yawDelta,
            pitchDelta,
            playerGliding,
            rayTraceHit,
            snap,
            target.getBoundingBox(),
            phaseAngle,
            this.frameDelta,
            defaultReturnSpeed,
            mode
        );
    }

    public AimOutput stepTowardsTarget(AimFrame frame, float maxYawStep, float maxPitchStep) {
        if (frame == null) {
            return null;
        }
        float clampedYawStep = MathHelper.clamp(frame.yawDelta(), -Math.abs(maxYawStep), Math.abs(maxYawStep));
        float clampedPitchStep = MathHelper.clamp(frame.pitchDelta(), -Math.abs(maxPitchStep), Math.abs(maxPitchStep));

        float nextYaw = (float) MathHelper.wrapDegrees(frame.currentYaw() + clampedYawStep);
        float nextPitch = MathHelper.clamp(frame.currentPitch() + clampedPitchStep, MIN_PITCH, MAX_PITCH);

        AimOutput out = AimOutput.passThrough(nextYaw, nextPitch, frame.defaultReturnSpeed());
        return new AimOutput(out.yaw(), out.pitch(), maxYawStep, maxPitchStep, frame.snap());
    }

    @FunctionalInterface
    public interface LineOfSightPredicate {
        boolean test(float yaw, float pitch, double maxReach, LivingEntity target, boolean ignoreWalls, Box targetBox);
    }
}
