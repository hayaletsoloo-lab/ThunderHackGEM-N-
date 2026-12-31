package thunder.hack.features.modules.client;

import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import thunder.hack.core.Managers;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.events.impl.EventFixVelocity;
import thunder.hack.events.impl.EventKeyboardInput;
import thunder.hack.events.impl.EventPlayerJump;
import thunder.hack.events.impl.EventPlayerTravel;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.combat.Aura;
import thunder.hack.setting.Setting;

public class Rotations extends Module {
    public Rotations() {
        super("Rotations", Category.CLIENT);
    }

    private final Setting<MoveFix> moveFix = new Setting<>("MoveFix", MoveFix.Off);
    public final Setting<Boolean> clientLook = new Setting<>("ClientLook", false);

    private enum MoveFix {
        Off, Focused, Free
    }

    public float fixRotation = Float.NaN;
    private float prevYaw, prevPitch;
    private float lastBypassYaw = Float.NaN;

    private float getActiveFixYaw() {
        if (mc.player == null) return 0.0f;
        if (!Float.isNaN(fixRotation)) {
            return fixRotation;
        }
        if (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null
                && ModuleManager.aura.rotationMode.getValue() != Aura.Mode.None) {
            return ModuleManager.aura.rotationYaw;
        }
        return mc.player.getYaw();
    }

    private boolean canApplyMoveFix() {
        if (mc.player == null || mc.player.isRiding() || moveFix.getValue() == MoveFix.Off) {
            return false;
        }
        if (mc.player.isFallFlying()) {
            return !Float.isNaN(fixRotation)
                    || (ModuleManager.aura != null && ModuleManager.aura.isEnabled() && Aura.target != null);
        }
        return !Float.isNaN(fixRotation);
    }

    private float stepWithSafeGcd(float currentYaw, float desiredYaw, float maxStepDeg) {
        if (mc.player == null) return desiredYaw;
        if (Float.isNaN(currentYaw)) {
            currentYaw = mc.player.getYaw();
        }
        float safeMaxStep = Math.max(0.1f, Math.abs(maxStepDeg));
        float diff = MathHelper.wrapDegrees(desiredYaw - currentYaw);
        float clamped = MathHelper.clamp(diff, -safeMaxStep, safeMaxStep);

        double sensitivity = mc.options != null && mc.options.getMouseSensitivity() != null
                ? mc.options.getMouseSensitivity().getValue()
                : 0.5;
        double f = sensitivity * 0.6 + 0.2;
        double gcd = f * f * f * 1.2;

        if (gcd > 1.0E-5 && Math.abs(clamped) > gcd) {
            double steps = Math.round(clamped / gcd);
            clamped = (float) (steps * gcd);
            clamped = MathHelper.clamp(clamped, -safeMaxStep, safeMaxStep);
        }

        return MathHelper.wrapDegrees(currentYaw + clamped);
    }

    public void syncFromAura(float auraYaw, float maxStepDeg) {
        if (mc.player == null) return;
        lastBypassYaw = stepWithSafeGcd(lastBypassYaw, auraYaw, maxStepDeg);
        fixRotation = lastBypassYaw;
    }

    public void resetAuraSync() {
        if (mc.player != null) {
            lastBypassYaw = mc.player.getYaw();
            fixRotation = Float.NaN;
        } else {
            lastBypassYaw = Float.NaN;
            fixRotation = Float.NaN;
        }
    }

    public float applyBypassYaw(float desiredYaw, float maxStepDeg) {
        if (mc.player == null) return desiredYaw;
        lastBypassYaw = stepWithSafeGcd(lastBypassYaw, desiredYaw, maxStepDeg);
        fixRotation = lastBypassYaw;
        return lastBypassYaw;
    }

    public void onJump(EventPlayerJump e) {
        if (!canApplyMoveFix())
            return;

        float targetYaw = getActiveFixYaw();
        if (e.isPre()) {
            prevYaw = mc.player.getYaw();
            mc.player.setYaw(targetYaw);
        } else {
            mc.player.setYaw(prevYaw);
        }
    }

    public void onPlayerMove(EventFixVelocity event) {
        if (!canApplyMoveFix())
            return;

        float targetYaw = getActiveFixYaw();
        if (moveFix.getValue() == MoveFix.Free || moveFix.getValue() == MoveFix.Focused) {
            event.setVelocity(fix(targetYaw, event.getMovementInput(), event.getSpeed()));
        }
    }

    public void modifyVelocity(EventPlayerTravel e) {
        if (mc.player == null || mc.player.isRiding()) {
            return;
        }

        boolean elytraAuraActive = ModuleManager.aura != null
                && ModuleManager.aura.isEnabled()
                && Aura.target != null
                && ModuleManager.aura.rotationMode.not(Aura.Mode.None)
                && mc.player.isFallFlying()
                && Managers.PLAYER.ticksElytraFlying > 5;

        if (elytraAuraActive) {
            float travelYaw = getActiveFixYaw();
            if (e.isPre()) {
                prevYaw = mc.player.getYaw();
                prevPitch = mc.player.getPitch();

                mc.player.setYaw(travelYaw);
                mc.player.setPitch(ModuleManager.aura.rotationPitch);
            } else {
                mc.player.setYaw(prevYaw);
                mc.player.setPitch(prevPitch);
            }
        }

        if (moveFix.getValue() == MoveFix.Focused && canApplyMoveFix()) {
            float targetYaw = getActiveFixYaw();
            if (e.isPre()) {
                if (!elytraAuraActive) {
                    prevYaw = mc.player.getYaw();
                }
                mc.player.setYaw(targetYaw);
            } else if (!elytraAuraActive) {
                mc.player.setYaw(prevYaw);
            }
        }
    }

    public void onKeyInput(EventKeyboardInput e) {
        if (!canApplyMoveFix() || mc.player.input == null)
            return;

        float targetYaw = getActiveFixYaw();
        if (moveFix.getValue() == MoveFix.Free) {
            float mF = mc.player.input.movementForward;
            float mS = mc.player.input.movementSideways;
            float delta = (mc.player.getYaw() - targetYaw) * MathHelper.RADIANS_PER_DEGREE;
            float cos = MathHelper.cos(delta);
            float sin = MathHelper.sin(delta);

            mc.player.input.movementSideways = MathHelper.clamp(mS * cos - mF * sin, -1.0f, 1.0f);
            mc.player.input.movementForward = MathHelper.clamp(mF * cos + mS * sin, -1.0f, 1.0f);
        } else if (moveFix.getValue() == MoveFix.Focused) {
            mc.player.input.movementForward = MathHelper.clamp(mc.player.input.movementForward, -1.0f, 1.0f);
            mc.player.input.movementSideways = MathHelper.clamp(mc.player.input.movementSideways, -1.0f, 1.0f);
        }
    }

    private Vec3d fix(float yaw, Vec3d movementInput, float speed) {
        double d = movementInput.lengthSquared();
        if (d < 1.0E-7)
            return Vec3d.ZERO;
        Vec3d vec3d = (d > 1.0 ? movementInput.normalize() : movementInput).multiply(speed);
        float f = MathHelper.sin(yaw * MathHelper.RADIANS_PER_DEGREE);
        float g = MathHelper.cos(yaw * MathHelper.RADIANS_PER_DEGREE);
        return new Vec3d(vec3d.x * (double) g - vec3d.z * (double) f, vec3d.y, vec3d.z * (double) g + vec3d.x * (double) f);
    }

    @Override
    public boolean isToggleable() {
        return false;
    }
}
