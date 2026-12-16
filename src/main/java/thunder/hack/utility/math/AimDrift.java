package thunder.hack.utility.math;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.ThreadLocalRandom;

public class AimDrift {
    public static final int MIN_SEGMENT = 10;
    public static final int MAX_SEGMENT = 24;
    public static final float VERTICAL_CENTRE = 0.68f;
    public static final float VERTICAL_REACH = 0.26f;
    public static final float SWING_TIGHTEN = 0.5f;

    private int owner = Integer.MIN_VALUE;
    
    private final float[] px = new float[4];
    private final float[] py = new float[4];
    private final float[] pz = new float[4];

    private float time = 0.0f;
    private int index = 0;

    public void reset() {
        owner = Integer.MIN_VALUE;
        time = 0.0f;
        index = 0;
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

        return new Vec3d(targetX, blendedY, targetZ);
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
}
