package thunder.hack.features.modules.combat;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.BlockState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.player.ElytraHelper;
import thunder.hack.setting.Setting;
import thunder.hack.utility.Timer;
import thunder.hack.utility.render.Render3DEngine;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

public class ElytraTarget extends Module {
    public final Setting<Float> detectRange = new Setting<>("DetectRange", 30.0f, 5.0f, 100.0f);
    public final Setting<Boolean> elytraLag = new Setting<>("ElytraLag", false);
    public final Setting<Float> lagDistance = new Setting<>("LagDistance", 7.0f, 3.0f, 15.0f, v -> elytraLag.getValue());
    public final Setting<Boolean> elytraOvertake = new Setting<>("ElytraOvertake", false);
    public final Setting<OvertakePredictMode> predictMode = new Setting<>("PredictMode", OvertakePredictMode.Velocity, v -> elytraOvertake.getValue());
    public final Setting<Integer> bpsPredictTicks = new Setting<>("BPSPredictTicks", 15, 5, 30, v -> elytraOvertake.getValue());
    public final Setting<Float> predictStrength = new Setting<>("PredictStrength", 3.0f, 0.0f, 10.0f, v -> elytraOvertake.getValue());
    public final Setting<OvertakeMode> overtakeMode = new Setting<>("OvertakeMode", OvertakeMode.Legit, v -> elytraOvertake.getValue());
    public final Setting<Boolean> renderPredict = new Setting<>("RenderPredict", false, v -> elytraOvertake.getValue());

    private final Timer waypointRefreshTimer = new Timer();
    private final Timer lagPulseTimer = new Timer();
    private final Timer lagHoldTimer = new Timer();
    private final Timer lagResetTimer = new Timer();
    private final List<Vec3d> candidateOffsets = new ArrayList<>();

    public Vec3d predictedPoint;
    private FlightPhase phase = FlightPhase.LEAVING;
    private boolean lagActive = false;
    private boolean forceNewWaypoint = false;
    private int orbitDirection = 1;

    public ElytraTarget() {
        super("ElytraTarget", Category.COMBAT);
    }

    public boolean isLagging() {
        return lagActive;
    }

    public void notifyAttack(Entity attacked) {
        if (attacked != null) {
            orbitDirection = -orbitDirection;
            phase = FlightPhase.LEAVING;
            forceNewWaypoint = true;
        }
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null) {
            resetState();
            return;
        }

        Entity currentTarget = Aura.target;
        if (!elytraLag.getValue()
                || !mc.player.isFallFlying()
                || !(currentTarget instanceof LivingEntity livingTarget)
                || !livingTarget.isAlive()
                || mc.player.distanceTo(livingTarget) >= 15.0f
                || livingTarget.isFallFlying()) {
            resetState();
            return;
        }

        Vec3d eyePos = mc.player.getEyePos();
        Vec3d targetEyePos = livingTarget.getEyePos();
        double horizDist = Math.hypot(targetEyePos.x - eyePos.x, targetEyePos.z - eyePos.z);
        double totalDist = eyePos.distanceTo(targetEyePos);

        if (isCollidingOrBlocked()) {
            lagHoldTimer.reset();
            phase = FlightPhase.LEAVING;
            updateLagWaypoint(eyePos, targetEyePos, livingTarget);
            triggerFireworkIfReady();
            lagActive = true;
        } else {
            lagActive = false;
            if (phase == FlightPhase.ATTACK) {
                stepAttackPhase(eyePos, targetEyePos, horizDist);
            } else {
                stepLeavingPhase(eyePos, targetEyePos, livingTarget, horizDist);
            }
            checkLagTimeout(totalDist);
        }

        if (elytraOvertake.getValue()) {
            predictedPoint = computeOvertakePoint(eyePos, targetEyePos, livingTarget);
        }
    }

    @Override
    public void onRender3D(MatrixStack matrices) {
        if (!renderPredict.getValue() || predictedPoint == null || mc.player == null) return;
        Box box = new Box(predictedPoint.subtract(0.3, 0.3, 0.3), predictedPoint.add(0.3, 0.3, 0.3));
        Render3DEngine.drawBoxOutline(box, Color.CYAN, 1.5f);
    }

    private Vec3d computeOvertakePoint(Vec3d eyePos, Vec3d targetEyePos, LivingEntity target) {
        Vec3d baseVel = predictMode.getValue() == OvertakePredictMode.Rotation
                ? target.getRotationVector().multiply(target.getVelocity().length())
                : target.getVelocity();

        double scale = predictStrength.getValue() * (bpsPredictTicks.getValue() / 15.0);
        Vec3d predictedPos = targetEyePos.add(baseVel.multiply(scale));

        if (overtakeMode.getValue() == OvertakeMode.FullRage) {
            return predictedPos;
        }
        if (overtakeMode.getValue() == OvertakeMode.SemiRage) {
            return targetEyePos.lerp(predictedPos, 0.65);
        }

        Vec3d safePos = raycastSafePoint(eyePos, predictedPos.subtract(eyePos), eyePos.distanceTo(predictedPos));
        return safePos != null ? safePos : targetEyePos.lerp(predictedPos, 0.35);
    }

    private void stepAttackPhase(Vec3d eyePos, Vec3d targetEyePos, double horizDist) {
        boolean clearPath = isSpaceClear(targetEyePos) && hasClearLineOfSight(eyePos, targetEyePos);
        if (clearPath) {
            predictedPoint = targetEyePos;
            if (horizDist <= lagDistance.getValue() * 0.6) {
                phase = FlightPhase.LEAVING;
            }
        } else {
            Vec3d toTarget = targetEyePos.subtract(eyePos);
            double clampedDist = Math.min(toTarget.length(), lagDistance.getValue() + 4.0);
            Vec3d fallback = raycastSafePoint(eyePos, toTarget, clampedDist);
            if (fallback != null && fallback.distanceTo(eyePos) >= 2.0) {
                predictedPoint = fallback;
            } else {
                phase = FlightPhase.LEAVING;
            }
        }
    }

    private void stepLeavingPhase(Vec3d eyePos, Vec3d targetEyePos, LivingEntity target, double horizDist) {
        boolean needNewPoint = forceNewWaypoint
                || predictedPoint == null
                || eyePos.distanceTo(predictedPoint) < 2.5
                || !isWaypointValid(eyePos, targetEyePos, predictedPoint);

        if (needNewPoint) {
            predictedPoint = selectBestOrbitWaypoint(eyePos, targetEyePos, target);
            forceNewWaypoint = false;
        }

        if (horizDist > lagDistance.getValue()) {
            phase = FlightPhase.ATTACK;
            triggerFireworkIfReady();
        }
    }

    private void updateLagWaypoint(Vec3d eyePos, Vec3d targetEyePos, LivingEntity target) {
        if (!lagActive || predictedPoint == null || waypointRefreshTimer.passedMs(300L)) {
            Vec3d best = selectEscapeWaypoint(eyePos, targetEyePos, target, 7.0);
            if (best != null) {
                predictedPoint = best;
            }
            waypointRefreshTimer.reset();
        }
    }

    private Vec3d selectBestOrbitWaypoint(Vec3d eyePos, Vec3d targetEyePos, LivingEntity target) {
        Vec3d awayDir = computeAwayDirection(target, eyePos, targetEyePos);
        Vec3d sideDir = computeSideDirection(awayDir);
        double radius = Math.max(5.0, lagDistance.getValue());

        candidateOffsets.clear();
        addOffsetRing(awayDir, sideDir, radius);
        addOffsetRing(awayDir, sideDir, radius + 2.5);
        addOffsetRing(awayDir, sideDir, radius + 5.0);

        float yaw = mc.player.getYaw();
        float pitch = mc.player.getPitch();
        Vec3d bestOffset = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Vec3d offset : candidateOffsets) {
            double hDist = Math.hypot(offset.x, offset.z);
            if (hDist < 5.0) continue;

            Vec3d worldPoint = targetEyePos.add(offset);
            if (worldPoint.distanceTo(eyePos) < 4.0) continue;
            if (!isSpaceClear(worldPoint) || !hasClearLineOfSight(eyePos, worldPoint)) continue;

            double heightPenalty = Math.max(0.0, offset.y) / Math.max(0.5, hDist);
            double forwardAlign = Math.max(0.0, (offset.x * awayDir.x + offset.z * awayDir.z) / hDist);
            double angleDelta = computeAngleCost(eyePos, worldPoint, yaw, pitch);
            double sideSign = offset.x * sideDir.x + offset.z * sideDir.z;
            double sideBonus = (sideSign * orbitDirection > 0.0) ? 4.0 : 0.0;

            double score = -angleDelta + forwardAlign * 6.0 + hDist * 0.2 - heightPenalty * 12.0 + sideBonus;
            if (score > bestScore) {
                bestScore = score;
                bestOffset = offset;
            }
        }

        return bestOffset != null ? targetEyePos.add(bestOffset) : selectEscapeWaypoint(eyePos, targetEyePos, target, radius + 5.0);
    }

    private Vec3d selectEscapeWaypoint(Vec3d eyePos, Vec3d targetEyePos, LivingEntity target, double range) {
        Vec3d awayDir = computeAwayDirection(target, eyePos, targetEyePos);
        Vec3d sideDir = computeSideDirection(awayDir);

        List<Vec3d> dirs = new ArrayList<>();
        dirs.add(awayDir);
        dirs.add(awayDir.add(sideDir).normalize());
        dirs.add(awayDir.subtract(sideDir).normalize());
        dirs.add(sideDir);
        dirs.add(sideDir.negate());
        dirs.add(new Vec3d(0.0, -1.0, 0.0));
        dirs.add(new Vec3d(0.0, 1.0, 0.0));

        Vec3d bestPoint = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Vec3d dir : dirs) {
            Vec3d candidate = raycastSafePoint(eyePos, dir, range);
            if (candidate == null) continue;
            double dist = candidate.distanceTo(eyePos);
            if (dist < 1.0) continue;

            Vec3d norm = dir.normalize();
            double align = Math.max(0.0, norm.dotProduct(awayDir));
            double upBias = Math.max(0.0, norm.y) * 4.0;
            double score = dist * 1.5 + align * 2.0 - upBias;
            if (score > bestScore) {
                bestScore = score;
                bestPoint = candidate;
            }
        }

        if (bestPoint != null) {
            return bestPoint;
        }

        Vec3d horizFallback = new Vec3d(awayDir.x, 0.0, awayDir.z);
        if (horizFallback.lengthSquared() < 1.0E-4) {
            horizFallback = new Vec3d(1.0, 0.0, 0.0);
        }
        return eyePos.add(horizFallback.normalize().multiply(2.0));
    }

    private void addOffsetRing(Vec3d awayDir, Vec3d sideDir, double dist) {
        double sideSpread = dist * 0.5;
        double yShift = MathHelper.clamp(dist * 0.3, -1.5, 1.5);
        candidateOffsets.add(awayDir.multiply(dist).add(0.0, yShift, 0.0));
        candidateOffsets.add(awayDir.multiply(dist).add(sideDir.multiply(sideSpread)).add(0.0, yShift, 0.0));
        candidateOffsets.add(awayDir.multiply(dist).add(sideDir.multiply(-sideSpread)).add(0.0, yShift, 0.0));
        candidateOffsets.add(sideDir.multiply(dist).add(0.0, yShift, 0.0));
        candidateOffsets.add(sideDir.multiply(-dist).add(0.0, yShift, 0.0));
    }

    private Vec3d computeAwayDirection(LivingEntity target, Vec3d eyePos, Vec3d targetEyePos) {
        Vec3d vel = target.getVelocity();
        Vec3d horizVel = new Vec3d(vel.x, 0.0, vel.z);
        if (horizVel.lengthSquared() < 1.0E-4) {
            Vec3d look = target.getRotationVector();
            horizVel = new Vec3d(look.x, 0.0, look.z);
        }
        if (horizVel.lengthSquared() < 1.0E-4) {
            horizVel = new Vec3d(targetEyePos.x - eyePos.x, 0.0, targetEyePos.z - eyePos.z);
        }
        if (horizVel.lengthSquared() < 1.0E-4) {
            return new Vec3d(0.0, 0.0, 1.0);
        }
        return horizVel.normalize().negate();
    }

    private Vec3d computeSideDirection(Vec3d awayDir) {
        Vec3d perp = new Vec3d(-awayDir.z, 0.0, awayDir.x);
        return perp.lengthSquared() < 1.0E-4 ? new Vec3d(1.0, 0.0, 0.0) : perp.normalize();
    }

    private double computeAngleCost(Vec3d eyePos, Vec3d point, float yaw, float pitch) {
        double dx = point.x - eyePos.x;
        double dy = point.y - eyePos.y;
        double dz = point.z - eyePos.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        if (horiz < 1.0E-4) {
            return Math.abs(pitch) + 180.0;
        }
        float desiredYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
        float desiredPitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));
        double yawDiff = Math.abs(MathHelper.wrapDegrees(desiredYaw - yaw));
        double pitchDiff = Math.abs(desiredPitch - pitch);
        return yawDiff + pitchDiff;
    }

    private boolean isWaypointValid(Vec3d eyePos, Vec3d targetEyePos, Vec3d candidate) {
        if (candidate == null) return false;
        double hDist = Math.hypot(candidate.x - targetEyePos.x, candidate.z - targetEyePos.z);
        return hDist >= 2.5 && isSpaceClear(candidate) && hasClearLineOfSight(eyePos, candidate);
    }

    private boolean hasClearLineOfSight(Vec3d from, Vec3d to) {
        Vec3d diff = to.subtract(from);
        double dist = diff.length();
        if (dist < 1.0E-4) return true;
        int steps = Math.max(2, (int) Math.ceil(dist / 0.4));
        for (int i = 1; i <= steps; i++) {
            Vec3d sample = from.add(diff.multiply((double) i / steps));
            if (!isSpaceClear(sample)) {
                return false;
            }
        }
        return true;
    }

    private Vec3d raycastSafePoint(Vec3d origin, Vec3d dir, double maxDist) {
        if (dir.lengthSquared() < 1.0E-4) return null;
        Vec3d norm = dir.normalize();
        int steps = Math.max(2, (int) Math.ceil(maxDist / 0.4));
        Vec3d lastSafe = null;
        for (int i = 1; i <= steps; i++) {
            Vec3d candidate = origin.add(norm.multiply(maxDist * i / steps));
            if (!isSpaceClear(candidate)) {
                break;
            }
            lastSafe = candidate;
        }
        return lastSafe;
    }

    private boolean isSpaceClear(Vec3d point) {
        if (mc.player == null || mc.world == null) return false;
        Box moved = mc.player.getBoundingBox()
                .offset(point.x - mc.player.getX(), point.y - mc.player.getEyeY(), point.z - mc.player.getZ())
                .expand(0.3);
        return mc.world.isSpaceEmpty(mc.player, moved)
                && !mc.world.containsFluid(moved)
                && !containsLeavesOrGlass(moved);
    }

    private boolean isCollidingOrBlocked() {
        if (mc.player == null || mc.world == null) return false;
        if (mc.player.horizontalCollision) return true;
        Box expanded = mc.player.getBoundingBox().expand(0.02);
        return !mc.world.isSpaceEmpty(mc.player, expanded);
    }

    private boolean containsLeavesOrGlass(Box box) {
        if (mc.world == null) return false;
        BlockPos min = BlockPos.ofFloored(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.ofFloored(box.maxX, box.maxY, box.maxZ);
        for (BlockPos pos : BlockPos.iterate(min, max)) {
            BlockState state = mc.world.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.isIn(BlockTags.LEAVES)) return true;
            String path = Registries.BLOCK.getId(state.getBlock()).getPath();
            if (path.contains("glass")) return true;
        }
        return false;
    }

    private void checkLagTimeout(double dist) {
        if (dist > lagDistance.getValue() && lagPulseTimer.passedMs(250L)) {
            lagPulseTimer.reset();
            lagHoldTimer.reset();
        }
        if (lagHoldTimer.passedMs(1000L) && lagResetTimer.passedMs(1000L)) {
            lagResetTimer.reset();
        }
    }

    private void triggerFireworkIfReady() {
        if (!lagPulseTimer.passedMs(250L)) return;
        ElytraHelper helper = ElytraHelper.getInstance();
        if (helper != null) {
            helper.useFireworkRocket();
        }
    }

    private void resetState() {
        predictedPoint = null;
        phase = FlightPhase.LEAVING;
        lagActive = false;
        forceNewWaypoint = false;
    }

    @Override
    public void onDisable() {
        resetState();
    }

    public enum OvertakePredictMode {
        Rotation,
        Velocity
    }

    public enum OvertakeMode {
        Legit,
        FullRage,
        SemiRage
    }

    private enum FlightPhase {
        ATTACK,
        LEAVING
    }
}
