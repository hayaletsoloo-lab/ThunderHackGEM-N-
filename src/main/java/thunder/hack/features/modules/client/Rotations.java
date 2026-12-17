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

    public float fixRotation;
    private float prevYaw, prevPitch;
    private float lastBypassYaw;

    private boolean canApplyMoveFix() {
        return mc.player != null && !Float.isNaN(fixRotation) && !mc.player.isRiding() && moveFix.getValue() != MoveFix.Off;
    }

    // Aura'nin hesapladigi yaw degerini Rotations hareket duzeltmesiyle senkronize eder
    public void syncFromAura(float auraYaw, float maxStepDeg) {
        if (mc.player == null) return;
        if (Float.isNaN(lastBypassYaw)) {
            lastBypassYaw = mc.player.getYaw();
        }
        float diff = MathHelper.wrapDegrees(auraYaw - lastBypassYaw);
        float clamped = MathHelper.clamp(diff, -maxStepDeg, maxStepDeg);

        double gcd = Math.pow(mc.options.getMouseSensitivity().getValue() * 0.6 + 0.2, 3.0) * 1.2;
        if (gcd > 0.0) {
            clamped -= (float) (clamped % gcd);
        }

        lastBypassYaw = MathHelper.wrapDegrees(lastBypassYaw + clamped);
        fixRotation = lastBypassYaw;
    }

    public void resetAuraSync() {
        if (mc.player != null) {
            lastBypassYaw = mc.player.getYaw();
            fixRotation = mc.player.getYaw();
        }
    }

    // ElytraTarget ve combat modulleri icin kademeli/GCD uyumlu bypass yaw hesabi
    public float applyBypassYaw(float desiredYaw, float maxStepDeg) {
        if (mc.player == null) return desiredYaw;
        if (Float.isNaN(lastBypassYaw)) {
            lastBypassYaw = mc.player.getYaw();
        }
        float diff = MathHelper.wrapDegrees(desiredYaw - lastBypassYaw);
        float clamped = MathHelper.clamp(diff, -maxStepDeg, maxStepDeg);

        double gcd = Math.pow(mc.options.getMouseSensitivity().getValue() * 0.6 + 0.2, 3.0) * 1.2;
        if (gcd > 0.0) {
            clamped -= (float) (clamped % gcd);
        }

        lastBypassYaw = MathHelper.wrapDegrees(lastBypassYaw + clamped);
        fixRotation = lastBypassYaw;
        return lastBypassYaw;
    }

    public void onJump(EventPlayerJump e) {
        if (!canApplyMoveFix())
            return;

        if (e.isPre()) {
            prevYaw = mc.player.getYaw();
            mc.player.setYaw(fixRotation);
        } else mc.player.setYaw(prevYaw);
    }

    public void onPlayerMove(EventFixVelocity event) {
        if (!canApplyMoveFix())
            return;

        if (moveFix.getValue() == MoveFix.Free || moveFix.getValue() == MoveFix.Focused) {
            event.setVelocity(fix(fixRotation, event.getMovementInput(), event.getSpeed()));
        }
    }

    public void modifyVelocity(EventPlayerTravel e) {
        if (ModuleManager.aura.isEnabled() && ModuleManager.aura.target != null && ModuleManager.aura.rotationMode.not(Aura.Mode.None)
                && ModuleManager.aura.elytraTarget.getValue() && Managers.PLAYER.ticksElytraFlying > 5) {
            if (e.isPre()) {
                prevYaw = mc.player.getYaw();
                prevPitch = mc.player.getPitch();

                mc.player.setYaw(fixRotation);
                mc.player.setPitch(ModuleManager.aura.rotationPitch);
            } else {
                mc.player.setYaw(prevYaw);
                mc.player.setPitch(prevPitch);
            }
            return;
        }

        if (moveFix.getValue() == MoveFix.Focused && !Float.isNaN(fixRotation) && mc.player != null && !mc.player.isRiding()) {
            if (e.isPre()) {
                prevYaw = mc.player.getYaw();
                mc.player.setYaw(fixRotation);
            } else {
                mc.player.setYaw(prevYaw);
            }
        }
    }

    public void onKeyInput(EventKeyboardInput e) {
        if (!canApplyMoveFix() || mc.player.input == null)
            return;

        if (moveFix.getValue() == MoveFix.Free) {
            float mF = mc.player.input.movementForward;
            float mS = mc.player.input.movementSideways;
            float delta = (mc.player.getYaw() - fixRotation) * MathHelper.RADIANS_PER_DEGREE;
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
