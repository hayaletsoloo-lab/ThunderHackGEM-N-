package thunder.hack.features.modules.combat;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.ThreadLocalRandom;

public class AimDrift {
    private static final int MIN_SEGMENT = 10;
    private static final int MAX_SEGMENT = 24;
    private static final float VERTICAL_CENTRE = 0.68f;
    private static final float VERTICAL_REACH = 0.26f;
    private static final float SWINGTIGHTEN = 0.5f;

    private int owner = Integer.MIN_VALUE;

    private final float[] px = new float[4];
    private final float[] py = new float[4];
    private final float[] pz = new float[4];

    private float time = 0.0f;
    private int index = 0;

    public AimDrift() {
        reset();
    }

    public void reset() {
        owner = Integer.MIN_VALUE;
        time = 0.0f;
        index = 0;
        roll();
    }

    private void roll() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 4; i++) {
            px[i] = random.nextFloat();
            py[i] = random.nextFloat();
            pz[i] = random.nextFloat();
        }
    }

    public Vec3d update(Entity target, float spread, float step, Vec3d fallback) {
        if (target == null) {
            reset();
            return fallback;
        }

        if (target.getId() != owner) {
            owner = target.getId();
            time = 0.0f;
            index = 0;
            roll();
        }

        float clampedStep = MathHelper.clamp(step, 1.0f / MAX_SEGMENT, 1.0f / MIN_SEGMENT);
        time += clampedStep;

        if (time >= 1.0f) {
            time = 0.0f;
            index = (index + 1) % 4;
            ThreadLocalRandom random = ThreadLocalRandom.current();
            px[index] = random.nextFloat();
            py[index] = random.nextFloat();
            pz[index] = random.nextFloat();
        }

        int next = (index + 1) % 4;

        float xPct = MathHelper.lerp(time, px[index], px[next]);
        float yPct = MathHelper.lerp(time, py[index], py[next]);
        float zPct = MathHelper.lerp(time, pz[index], pz[next]);

        float tightenScale = MathHelper.clamp(SWINGTIGHTEN, 0.0f, 1.0f);
        float finalX = MathHelper.clamp(0.5f + (xPct - 0.5f) * spread * tightenScale, 0.0f, 1.0f);
        float finalZ = MathHelper.clamp(0.5f + (zPct - 0.5f) * spread * tightenScale, 0.0f, 1.0f);
        float finalY = MathHelper.clamp(VERTICAL_CENTRE + (yPct - 0.5f) * VERTICAL_REACH * spread, 0.0f, 1.0f);

        Box box = target.getBoundingBox();
        double x = MathHelper.lerp(finalX, box.minX, box.maxX);
        double y = MathHelper.lerp(finalY, box.minY, box.maxY);
        double z = MathHelper.lerp(finalZ, box.minZ, box.maxZ);

        return new Vec3d(x, y, z);
    }
}
