package thunder.hack.utility.math;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec2f;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.ThreadLocalRandom;

public class AimDrift {
    public static final int MIN_SEGMENT = 10;
    public static final int MAX_SEGMENT = 24;
    public static final float VERTICAL_CENTRE = 0.68f;
    public static final float VERTICAL_REACH = 0.26f;
    public static final float SWING_TIGHTEN = 0.5f;

    private static final int ELYTRA_PREDICTION_STEPS = 8;
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);
    private static final double MIN_TRACK_DELTA_SQ = 1.0E-4;
    private static final double GLIDE_DIVISOR = 8.0;
    private static final double GLIDE_HEIGHT_FACTOR = 0.25;
    private static final double MIN_GLIDE_HEIGHT_OFFSET = 0.1;
    private static final float MIN_PITCH = -89.9F;
    private static final float MAX_PITCH = 89.9F;

    private int owner = Integer.MIN_VALUE;

    private final float[] px = new float[4];
    private final float[] py = new float[4];
    private final float[] pz = new float[4];

    private float time = 0.0f;
    private int index = 0;

    private Vec3d predictedPoint = Vec3d.ZERO;
    private Vec3d resolveOverridePoint = null;
    private AimPointMode aimMode = AimPointMode.DRIFT_BOX;
    private long lastAttackTimeMs = 0L;
    private long attackCooldownMs = 0L;

    public enum AimPointMode {
        NONE,
        DRIFT_BOX,
        GLIDING_UP,
        ELYTRA_CHASE,
        ELYTRA_RESOLVE
    }

    public void reset() {
        owner = Integer.MIN_VALUE;
        time = 0.0f;
        index = 0;
        predictedPoint = Vec3d.ZERO;
        resolveOverridePoint = null;
        aimMode = AimPointMode.DRIFT_BOX;
        for (int i = 0; i < 4; i++) {
            px[i] = 0.0f;
            py[i] = 0.0f;
            pz[i] = 0.0f;
        }
    }

    public Vec3d update(Entity target, float spread, float step, Vec3d fallback) {
        if (target == null || !target.isAlive()) {
            return fallback;
        }

        int currentOwner = target.getId();
        if (owner != currentOwner) {
            owner = currentOwner;
            time = 0.0f;
            index = 0;
            initControlPoints(spread);
        }

        int segmentLength = Math.max(MIN_SEGMENT, Math.min(MAX_SEGMENT, Math.round(1.0f / Math.max(0.01f, step))));
        float advance = 1.0f / segmentLength;
        time += advance;

        if (time >= 1.0f) {
            time -= 1.0f;
            index = (index + 1) % 4;
            shiftNextPoint(spread);
        }

        float t = smoothStep(time);
        int i0 = index % 4;
        int i1 = (index + 1) % 4;

        float offsetX = MathHelper.lerp(t, px[i0], px[i1]) * SWING_TIGHTEN;
        float offsetY = MathHelper.lerp(t, py[i0], py[i1]) * SWING_TIGHTEN;
        float offsetZ = MathHelper.lerp(t, pz[i0], pz[i1]) * SWING_TIGHTEN;

        Box box = target.getBoundingBox();
        double baseY = box.minY + (box.maxY - box.minY) * VERTICAL_CENTRE;
        double clampedY = MathHelper.clamp(baseY + offsetY, box.minY + 0.1, box.maxY - 0.1);

        Vec3d base = (fallback != null) ? fallback : target.getPos().add(0.0, target.getEyeHeight(target.getPose()) * VERTICAL_CENTRE, 0.0);
        double targetX = target.getX() + offsetX;
        double targetZ = target.getZ() + offsetZ;
        double blendedY = MathHelper.lerp(0.65, base.y, clampedY);

        return switch (aimMode) {
            case NONE -> fallback;
            case ELYTRA_RESOLVE -> resolveOverridePoint != null ? resolveOverridePoint : new Vec3d(targetX, blendedY, targetZ);
            case ELYTRA_CHASE -> predictedPoint != Vec3d.ZERO ? predictedPoint : new Vec3d(targetX, blendedY, targetZ);
            case GLIDING_UP -> {
                float h = target.getHeight();
                double drop = Math.max(MIN_GLIDE_HEIGHT_OFFSET, h * GLIDE_HEIGHT_FACTOR);
                double glideY = MathHelper.clamp(target.getY() + h - drop, box.minY + 0.1, box.maxY - 0.1);
                yield new Vec3d(targetX, MathHelper.lerp(0.65, blendedY, glideY), targetZ);
            }
            case DRIFT_BOX -> new Vec3d(targetX, blendedY, targetZ);
        };
    }

    public void markAttack(long cooldownMs) {
        this.lastAttackTimeMs = System.currentTimeMillis();
        this.attackCooldownMs = Math.max(0L, cooldownMs);
    }

    public boolean isAttackTimingReady() {
        return (System.currentTimeMillis() - this.lastAttackTimeMs) >= this.attackCooldownMs;
    }

    public void selectMode(
            LivingEntity target,
            boolean playerGliding,
            boolean elytraTargetActive,
            boolean elytraChaseActive,
            Vec3d resolvePoint
    ) {
        if (target == null) {
            this.aimMode = AimPointMode.NONE;
            this.resolveOverridePoint = null;
            return;
        }

        this.resolveOverridePoint = resolvePoint;
        if (playerGliding && elytraTargetActive && resolvePoint != null) {
            this.aimMode = AimPointMode.ELYTRA_RESOLVE;
        } else if (elytraChaseActive) {
            this.aimMode = AimPointMode.ELYTRA_CHASE;
        } else if (playerGliding) {
            this.aimMode = AimPointMode.GLIDING_UP;
        } else {
            this.aimMode = AimPointMode.DRIFT_BOX;
        }
    }

    private Vec3d stepGlideVelocity(Vec3d vel, GlideStepParams p) {
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;
        double horizSpeed = Math.sqrt(vx * vx + vz * vz);

        vy += (p.slowFalling && vy <= 0.0) ? p.gravLiftSlow : p.gravLiftNormal;

        if (p.hasHorizontal && vy < 0.0) {
            double dive = vy * p.diveCoef;
            vx += p.lookX * dive;
            vy += dive;
            vz += p.lookZ * dive;
        }

        if (p.liftUp) {
            double lift = horizSpeed * p.liftCoef;
            vx -= p.lookX * lift;
            vy += lift * 3.2;
            vz -= p.lookZ * lift;
        }

        if (p.hasHorizontal) {
            vx += (p.lookX * horizSpeed - vx) * 0.1;
            vz += (p.lookZ * horizSpeed - vz) * 0.1;
        }

        return new Vec3d(vx * 0.99F, vy * 0.98F, vz * 0.99F);
    }

    private Vec3d simulateFutureOffset(LivingEntity entity, Vec2f viewAngles, double gravity) {
        Vec3d start = entity.getPos().add(0.0, 0.5, 0.0);
        Vec3d simPos = start;
        Vec3d vel = entity.getVelocity();

        float yawRad = viewAngles.x * DEG_TO_RAD;
        float pitchRad = viewAngles.y * DEG_TO_RAD;
        double lookX = -Math.sin(yawRad) * Math.cos(pitchRad);
        double lookZ = Math.cos(yawRad) * Math.cos(pitchRad);

        double horizLen = Math.sqrt(lookX * lookX + lookZ * lookZ);
        double cosPitchSq = MathHelper.square(Math.cos(pitchRad));
        boolean hasHor = horizLen > 0.0;
        boolean slowFalling = entity.hasStatusEffect(StatusEffects.SLOW_FALLING);
        double liftFactor = -1.0 + cosPitchSq * 0.75;

        GlideStepParams params = new GlideStepParams(
                hasHor ? lookX / horizLen : 0.0,
                hasHor ? lookZ / horizLen : 0.0,
                hasHor,
                gravity * liftFactor,
                Math.min(gravity, 0.01) * liftFactor,
                slowFalling,
                -0.1 * cosPitchSq,
                pitchRad < 0.0F && hasHor,
                -MathHelper.sin(pitchRad) * 0.04
        );

        for (int i = 0; i < ELYTRA_PREDICTION_STEPS; i++) {
            vel = stepGlideVelocity(vel, params);
            simPos = simPos.add(vel);
        }

        return simPos.subtract(start);
    }

    public Vec3d updatePredictedPoint(LivingEntity entity, Vec2f viewAngles, double gravity, float leadDistance) {
        if (entity == null) {
            this.predictedPoint = Vec3d.ZERO;
            return Vec3d.ZERO;
        }

        Vec3d basePos = entity.getPos().add(0.0, 0.5, 0.0);
        Vec3d delta = simulateFutureOffset(entity, viewAngles, gravity);

        if (delta.lengthSquared() < MIN_TRACK_DELTA_SQ) {
            this.predictedPoint = basePos;
            return basePos;
        }

        double dist = delta.length();
        Vec3d dir = delta.multiply(1.0 / dist);
        float scale = (float) (dist / GLIDE_DIVISOR);

        this.predictedPoint = basePos.add(dir.multiply(leadDistance * scale));
        return this.predictedPoint;
    }

    public float[] computeTargetAngles(Vec3d eyePos, Vec3d aimPoint) {
        Vec3d delta = aimPoint.subtract(eyePos);
        double horiz = Math.hypot(delta.x, delta.z);
        float yaw = (float) MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90.0);
        float pitch = (float) MathHelper.wrapDegrees(Math.toDegrees(-Math.atan2(delta.y, horiz)));
        pitch = MathHelper.clamp(pitch, MIN_PITCH, MAX_PITCH);
        return new float[]{yaw, pitch};
    }

    private void initControlPoints(float spread) {
        for (int i = 0; i < 4; i++) {
            px[i] = randomHorizontal(spread);
            py[i] = randomVertical(spread);
            pz[i] = randomHorizontal(spread);
        }
    }

    private void shiftNextPoint(float spread) {
        int nextIdx = (index + 2) % 4;
        px[nextIdx] = randomHorizontal(spread);
        py[nextIdx] = randomVertical(spread);
        pz[nextIdx] = randomHorizontal(spread);
    }

    private float randomHorizontal(float spread) {
        float maxOffset = Math.max(0.05f, 0.35f * spread);
        return ThreadLocalRandom.current().nextFloat(-maxOffset, maxOffset);
    }

    private float randomVertical(float spread) {
        float maxVert = Math.max(0.03f, VERTICAL_REACH * spread);
        return ThreadLocalRandom.current().nextFloat(-maxVert, maxVert);
    }

    private float smoothStep(float x) {
        float clamped = MathHelper.clamp(x, 0.0f, 1.0f);
        return clamped * clamped * (3.0f - 2.0f * clamped);
    }

    private record GlideStepParams(
            double lookX,
            double lookZ,
            boolean hasHorizontal,
            double gravLiftNormal,
            double gravLiftSlow,
            boolean slowFalling,
            double diveCoef,
            boolean liftUp,
            double liftCoef
    ) {
    }
}
