package thunder.hack.features.modules.combat;

import baritone.api.BaritoneAPI;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.CatEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.ShulkerBulletEntity;
import net.minecraft.item.*;
import net.minecraft.network.packet.c2s.play.*;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerPositionLookS2CPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import org.jetbrains.annotations.NotNull;
import thunder.hack.ThunderHack;
import thunder.hack.core.Managers;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.core.manager.player.PlayerManager;
import thunder.hack.events.impl.EventSync;
import thunder.hack.events.impl.PacketEvent;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.client.ClientSettings;
import thunder.hack.features.modules.client.HudEditor;
import thunder.hack.features.modules.player.ElytraHelper;
import thunder.hack.gui.notification.Notification;
import thunder.hack.injection.accesors.ILivingEntity;
import thunder.hack.setting.Setting;
import thunder.hack.setting.impl.BooleanSettingGroup;
import thunder.hack.setting.impl.SettingGroup;
import thunder.hack.utility.Timer;
import thunder.hack.utility.interfaces.IOtherClientPlayerEntity;
import thunder.hack.utility.math.AimDrift;
import thunder.hack.utility.math.AuraAimController;
import thunder.hack.utility.math.MathUtility;
import thunder.hack.utility.player.AuraCritController;
import thunder.hack.utility.player.InteractionUtility;
import thunder.hack.utility.player.InventoryUtility;
import thunder.hack.utility.player.MovementUtility;
import thunder.hack.utility.player.PlayerUtility;
import thunder.hack.utility.render.Render2DEngine;
import thunder.hack.utility.render.Render3DEngine;
import thunder.hack.utility.render.animation.CaptureMark;

import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public class Aura extends Module {
    public final Setting<Float> attackRange = new Setting<>("Range", 3.0f, 1.0f, 6.0f);
    public final Setting<Float> wallRange = new Setting<>("ThroughWallsRange", 0.0f, 0.0f, 6.0f);
    public final Setting<Boolean> elytra = new Setting<>("ElytraOverride", false);
    public final Setting<Float> elytraAttackRange = new Setting<>("ElytraRange", 30.0f, 1.0f, 100.0f, v -> elytra.getValue());
    public final Setting<Float> elytraWallRange = new Setting<>("ElytraThroughWallsRange", 30.0f, 0.0f, 100.0f, v -> elytra.getValue());
    public final Setting<WallsBypass> wallsBypass = new Setting<>("WallsBypass", WallsBypass.Off, v -> getWallRange() > 0.0f);
    public final Setting<Integer> fov = new Setting<>("FOV", 180, 1, 180);
    public final Setting<Mode> rotationMode = new Setting<>("RotationMode", Mode.Track);
    public final Setting<Integer> interactTicks = new Setting<>("InteractTicks", 3, 1, 10, v -> rotationMode.getValue() == Mode.Interact);
    public final Setting<Switch> switchMode = new Setting<>("AutoWeapon", Switch.None);
    public final Setting<Boolean> onlyWeapon = new Setting<>("OnlyWeapon", false, v -> switchMode.getValue() != Switch.Silent);
    public final Setting<BooleanSettingGroup> smartCrit = new Setting<>("SmartCrit", new BooleanSettingGroup(true));
    public final Setting<Boolean> onlySpace = new Setting<>("OnlyCrit", false).addToGroup(smartCrit);
    public final Setting<Boolean> autoJump = new Setting<>("AutoJump", false).addToGroup(smartCrit);
    public final Setting<Boolean> shieldBreaker = new Setting<>("ShieldBreaker", true);
    public final Setting<Boolean> pauseWhileEating = new Setting<>("PauseWhileEating", false);
    public final Setting<Boolean> tpsSync = new Setting<>("TPSSync", false);
    public final Setting<Boolean> clientLook = new Setting<>("ClientLook", false);
    public final Setting<Boolean> pauseBaritone = new Setting<>("PauseBaritone", false);
    public final Setting<BooleanSettingGroup> oldDelay = new Setting<>("OldDelay", new BooleanSettingGroup(false));
    public final Setting<Integer> minCPS = new Setting<>("MinCPS", 7, 1, 20).addToGroup(oldDelay);
    public final Setting<Integer> maxCPS = new Setting<>("MaxCPS", 12, 1, 20).addToGroup(oldDelay);
    public final Setting<ESP> esp = new Setting<>("ESP", ESP.ThunderHack);
    public final Setting<SettingGroup> espGroup = new Setting<>("ESPSettings", new SettingGroup(false, 0), v -> esp.is(ESP.ThunderHackV2));
    public final Setting<Integer> espLength = new Setting<>("ESPLength", 14, 1, 40, v -> esp.is(ESP.ThunderHackV2)).addToGroup(espGroup);
    public final Setting<Integer> espFactor = new Setting<>("ESPFactor", 8, 1, 20, v -> esp.is(ESP.ThunderHackV2)).addToGroup(espGroup);
    public final Setting<Float> espShaking = new Setting<>("ESPShaking", 1.8f, 1.5f, 10.0f, v -> esp.is(ESP.ThunderHackV2)).addToGroup(espGroup);
    public final Setting<Float> espAmplitude = new Setting<>("ESPAmplitude", 3.0f, 0.1f, 8.0f, v -> esp.is(ESP.ThunderHackV2)).addToGroup(espGroup);
    public final Setting<Sort> sort = new Setting<>("Sort", Sort.LowestDistance);
    public final Setting<Boolean> lockTarget = new Setting<>("LockTarget", true);
    public final Setting<Boolean> elytraTarget = new Setting<>("ElytraTarget", true);
    public final Setting<SettingGroup> advanced = new Setting<>("Advanced", new SettingGroup(false, 0));
    public final Setting<Float> aimRange = new Setting<>("AimRange", 15.0f, 0.0f, 15.0f).addToGroup(advanced);
    public final Setting<Boolean> randomHitDelay = new Setting<>("RandomHitDelay", false).addToGroup(advanced);
    public final Setting<Boolean> pauseInInventory = new Setting<>("PauseInInventory", true).addToGroup(advanced);
    public final Setting<RayTrace> rayTrace = new Setting<>("RayTrace", RayTrace.OnlyTarget).addToGroup(advanced);
    public final Setting<Boolean> grimRayTrace = new Setting<>("GrimRayTrace", true).addToGroup(advanced);
    public final Setting<Boolean> unpressShield = new Setting<>("UnpressShield", true).addToGroup(advanced);
    public final Setting<Boolean> deathDisable = new Setting<>("DisableOnDeath", true).addToGroup(advanced);
    public final Setting<Boolean> tpDisable = new Setting<>("TPDisable", false).addToGroup(advanced);
    public final Setting<Boolean> pullDown = new Setting<>("FastFall", false).addToGroup(advanced);
    public final Setting<Boolean> onlyJumpBoost = new Setting<>("OnlyJumpBoost", false, v -> pullDown.getValue()).addToGroup(advanced);
    public final Setting<Float> pullValue = new Setting<>("PullValue", 3.0f, 0.0f, 20.0f, v -> pullDown.getValue()).addToGroup(advanced);
    public final Setting<AttackHand> attackHand = new Setting<>("AttackHand", AttackHand.MainHand).addToGroup(advanced);
    public final Setting<Resolver> resolver = new Setting<>("Resolver", Resolver.Advantage).addToGroup(advanced);
    public final Setting<Integer> backTicks = new Setting<>("BackTicks", 4, 1, 20, v -> resolver.is(Resolver.BackTrack)).addToGroup(advanced);
    public final Setting<Boolean> resolverVisualisation = new Setting<>("ResolverVisualisation", false, v -> !resolver.is(Resolver.Off)).addToGroup(advanced);
    public final Setting<AccelerateOnHit> accelerateOnHit = new Setting<>("AccelerateOnHit", AccelerateOnHit.Off).addToGroup(advanced);
    public final Setting<Integer> minYawStep = new Setting<>("MinYawStep", 65, 1, 180).addToGroup(advanced);
    public final Setting<Integer> maxYawStep = new Setting<>("MaxYawStep", 75, 1, 180).addToGroup(advanced);
    public final Setting<Float> aimedPitchStep = new Setting<>("AimedPitchStep", 1.0f, 0.0f, 90.0f).addToGroup(advanced);
    public final Setting<Float> maxPitchStep = new Setting<>("MaxPitchStep", 8.0f, 1.0f, 90.0f).addToGroup(advanced);
    public final Setting<Float> pitchAccelerate = new Setting<>("PitchAccelerate", 1.65f, 1.0f, 10.0f).addToGroup(advanced);
    public final Setting<Float> attackCooldown = new Setting<>("AttackCooldown", 0.9f, 0.5f, 1.0f).addToGroup(advanced);
    public final Setting<Float> attackBaseTime = new Setting<>("AttackBaseTime", 0.5f, 0.0f, 2.0f).addToGroup(advanced);
    public final Setting<Integer> attackTickLimit = new Setting<>("AttackTickLimit", 11, 0, 20).addToGroup(advanced);
    public final Setting<Float> critFallDistance = new Setting<>("CritFallDistance", 0.08f, 0.0f, 1.0f).addToGroup(advanced);
    public final Setting<Boolean> predict = new Setting<>("Predict", false).addToGroup(advanced);
    public final Setting<Float> predictMultiplier = new Setting<>("PredictMultiplier", 3.0f, 0.0f, 10.0f, v -> predict.getValue()).addToGroup(advanced);
    public final Setting<Boolean> visualTurn = new Setting<>("VisualTurn", false).addToGroup(advanced);
    public final Setting<SettingGroup> targets = new Setting<>("Targets", new SettingGroup(false, 0));
    public final Setting<Boolean> Players = new Setting<>("Players", true).addToGroup(targets);
    public final Setting<Boolean> Mobs = new Setting<>("Mobs", true).addToGroup(targets);
    public final Setting<Boolean> Animals = new Setting<>("Animals", true).addToGroup(targets);
    public final Setting<Boolean> Villagers = new Setting<>("Villagers", true).addToGroup(targets);
    public final Setting<Boolean> Slimes = new Setting<>("Slimes", true).addToGroup(targets);
    public final Setting<Boolean> hostiles = new Setting<>("Hostiles", true).addToGroup(targets);
    public final Setting<Boolean> onlyAngry = new Setting<>("OnlyAngryHostiles", true, v -> hostiles.getValue()).addToGroup(targets);
    public final Setting<Boolean> Projectiles = new Setting<>("Projectiles", true).addToGroup(targets);
    public final Setting<Boolean> ignoreInvisible = new Setting<>("IgnoreInvisibleEntities", false).addToGroup(targets);
    public final Setting<Boolean> ignoreNamed = new Setting<>("IgnoreNamed", false).addToGroup(targets);
    public final Setting<Boolean> ignoreTeam = new Setting<>("IgnoreTeam", false).addToGroup(targets);
    public final Setting<Boolean> ignoreCreative = new Setting<>("IgnoreCreative", true).addToGroup(targets);
    public final Setting<Boolean> ignoreNaked = new Setting<>("IgnoreNaked", false).addToGroup(targets);
    public final Setting<Boolean> ignoreShield = new Setting<>("AttackShieldingEntities", true).addToGroup(targets);

    public static Entity target;
    public float rotationYaw;
    public float rotationPitch;
    public float pitchAcceleration = 1.0f;
    private Vec3d rotationPoint = Vec3d.ZERO;
    private Vec3d rotationMotion = Vec3d.ZERO;
    private int hitTicks;
    private int trackticks;
    private boolean lookingAtHitbox;
    private int auraInitialSlot = -1;
    private final Timer delayTimer = new Timer();
    private final Timer pauseTimer = new Timer();
    private final AimDrift aimDrift = new AimDrift();
    private final AuraAimController aimController = new AuraAimController(aimDrift);
    private final AuraCritController critController = new AuraCritController();
    private boolean critTapSprintLocked = false;
    private double lastTargetDist = 0.0;
    private World lastWorld;
    public Box resolvedBox;
    static boolean wasTargeted = false;

    public Aura() {
        super("Aura", Category.COMBAT);
    }
    private double getEffectiveAttackRange() {
        return Math.min(3.0, attackRange.getValue());
    }

    private boolean isWithinStrictAttackRange(Entity entity) {
        if (mc.player == null || mc.world == null || entity == null) {
            return false;
        }
        if (!entity.isAlive() || entity.isRemoved()) {
            return false;
        }

        double maxRange = getEffectiveAttackRange();
        double maxSqDist = maxRange * maxRange;
        double sqDist = mc.player.getEyePos().squaredDistanceTo(entity.getBoundingBox().getCenter());
        if (sqDist > maxSqDist) {
            return false;
        }

        double wallLimit = Math.min(maxRange, getWallRange());
        if (!mc.player.canSee(entity) && sqDist > wallLimit * wallLimit) {
            return false;
        }

        return true;
    }

    private float getRange() {
        return elytra.getValue() && mc.player.isFallFlying() ? Math.min(3.0f, elytraAttackRange.getValue()) : Math.min(3.0f, attackRange.getValue());
    }

    private float getWallRange() {
        return elytra.getValue() && mc.player != null && mc.player.isFallFlying() ? elytraWallRange.getValue() : wallRange.getValue();
    }

    public boolean isAttackWindowActive() {
        if (target == null || mc.player == null || mc.world == null || !isWithinStrictAttackRange(target)) return false;
        boolean readyForAttack = isRotationLockedOnTarget();
        boolean cooldownReady = oldDelay.getValue().isEnabled()
                ? hitTicks <= 0
                : (getAttackCooldown() >= attackCooldown.getValue() && hitTicks <= 0);
        return readyForAttack && cooldownReady && isCritReadyForAttack();
    }

    private boolean isRotationLockedOnTarget() {
        if (target == null || mc.player == null) return false;
        if (lookingAtHitbox) return true;
        if (rotationMode.getValue() == Mode.None) return true;

        Vec3d eyePos = mc.player.getEyePos();
        Vec3d aimDir = Vec3d.fromPolar(rotationPitch, rotationYaw).normalize();
        Vec3d toCenter = target.getBoundingBox().getCenter().subtract(eyePos).normalize();
        double dot = aimDir.dotProduct(toCenter);
        return dot >= 0.94;
    }

    private boolean canLeaveFireworkForAttack() {
        ElytraHelper helper = ElytraHelper.getInstance();
        return helper != null && helper.canSwitchFromFirework();
    }

    private boolean isLegitFireworkHandlingAttack() {
        ElytraHelper helper = ElytraHelper.getInstance();
        return helper != null && helper.isLegitFireworkActive();
    }

    private boolean isCritRestricted() {
        if (mc.player == null) return true;
        return mc.player.hasStatusEffect(StatusEffects.BLINDNESS)
                || mc.player.hasStatusEffect(StatusEffects.LEVITATION)
                || mc.player.hasStatusEffect(StatusEffects.SLOW_FALLING)
                || mc.player.isInLava()
                || mc.player.inPowderSnow
                || mc.player.isClimbing()
                || mc.player.hasVehicle()
                || mc.player.getAbilities().flying
                || (mc.player.isTouchingWater() && !mc.options.jumpKey.isPressed());
    }

    private boolean isCritReadyForAttack() {
        if (mc.player == null) return true;
        if (!smartCrit.getValue().isEnabled()) return true;

        boolean cooldownReady = oldDelay.getValue().isEnabled()
                ? hitTicks <= 0
                : (getAttackCooldown() >= attackCooldown.getValue() && hitTicks <= 0);
        if (!cooldownReady) {
            return false;
        }

        if (isCritRestricted()) {
            return true;
        }

        if (mc.player.isFallFlying()) {
            return mc.player.getVelocity().y <= 0.05;
        }

        boolean fallingCrit = !mc.player.isOnGround() && mc.player.fallDistance > 0.0f;
        boolean needSpace = onlySpace.getValue() && mc.player.isOnGround() && mc.options.jumpKey.isPressed();
        if (fallingCrit || needSpace) {
            if (isCritTapActive() && mc.player.isSprinting()) {
                mc.player.setSprinting(false);
            }
            return true;
        }

        return autoCrit();
    }

    private boolean isCritTapActive() {
        if (mc.player == null || target == null) return false;
        if (!smartCrit.getValue().isEnabled() || isCritRestricted()) return false;
        if (mc.player.isOnGround() || mc.player.isFallFlying() || mc.player.isSubmergedInWater() || mc.player.isClimbing()) {
            return false;
        }
        boolean fallingCrit = mc.player.getVelocity().y < -0.05 && mc.player.fallDistance > 0.0f;
        float minCd = Math.min(0.85f, attackCooldown.getValue());
        boolean cooldownReady = oldDelay.getValue().isEnabled()
                ? hitTicks <= 0
                : (getAttackCooldown() >= minCd && hitTicks <= 0);
        return fallingCrit && cooldownReady && isWithinStrictAttackRange(target);
    }

    private void applyCritTapSprintReset() {
        if (mc.player == null) return;
        if (isCritTapActive()) {
            if (mc.player.isSprinting()) {
                mc.player.setSprinting(false);
            }
            if (mc.options != null && mc.options.sprintKey != null && mc.options.sprintKey.isPressed()) {
                mc.options.sprintKey.setPressed(false);
                critTapSprintLocked = true;
            }
        } else if (critTapSprintLocked) {
            releaseCritTapSprintLock();
        }
    }

    private void releaseCritTapSprintLock() {
        critTapSprintLocked = false;
        if (mc.player != null && mc.currentScreen == null && mc.options != null && mc.options.sprintKey != null) {
            long handle = mc.getWindow().getHandle();
            int sprintKeyCode = mc.options.sprintKey.getDefaultKey().getCode();
            boolean physicallyHeld = org.lwjgl.glfw.GLFW.glfwGetKey(handle, sprintKeyCode) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
            mc.options.sprintKey.setPressed(physicallyHeld);
        }
    }

    private Vec3d fixMovementVector(float fixYaw, Vec3d movementInput, float speed) {
        double d = movementInput.lengthSquared();
        if (d < 1.0E-7) {
            return Vec3d.ZERO;
        }
        Vec3d normalized = (d > 1.0 ? movementInput.normalize() : movementInput).multiply(speed);
        float yawRad = fixYaw * MathHelper.RADIANS_PER_DEGREE;
        float sin = MathHelper.sin(yawRad);
        float cos = MathHelper.cos(yawRad);
        return new Vec3d(
                normalized.x * cos - normalized.z * sin,
                normalized.y,
                normalized.z * cos + normalized.x * sin
        );
    }

    public Vec3d applyMovementFixVelocity(Vec3d movementInput, float speed) {
        if (mc.player == null || target == null || rotationMode.getValue() == Mode.None) {
            return null;
        }
        float fixYaw = (ModuleManager.rotations != null && !Float.isNaN(ModuleManager.rotations.fixRotation))
                ? ModuleManager.rotations.fixRotation
                : rotationYaw;
        return fixMovementVector(fixYaw, movementInput, speed);
    }

    public void auraLogic() {
        if (!haveWeapon()) {
            target = null;
            lastTargetDist = 0.0;
            releaseCritTapSprintLock();
            return;
        }
        handleKill();
        updateTarget();
        if (target == null) {
            lastTargetDist = 0.0;
            releaseCritTapSprintLock();
            if (ModuleManager.rotations != null) {
                ModuleManager.rotations.resetAuraSync();
            }
            return;
        }
        lastTargetDist = mc.player.distanceTo(target);
        applyCritTapSprintReset();
        boolean readyForAttack;
        if (grimRayTrace.getValue()) {
            readyForAttack = isRotationLockedOnTarget();
            calcRotations(autoCrit());
        } else {
            calcRotations(autoCrit());
            readyForAttack = isRotationLockedOnTarget();
        }
        boolean cooldownReady = oldDelay.getValue().isEnabled()
                ? hitTicks <= 0
                : (getAttackCooldown() >= attackCooldown.getValue() && hitTicks <= 0);

        if (readyForAttack && cooldownReady && isCritReadyForAttack() && isWithinStrictAttackRange(target)) {
            if (isLegitFireworkHandlingAttack()) {
                return;
            }
            if (shieldBreaker(false)) {
                return;
            }
            boolean blocking = preAttack();
            if (!(target instanceof PlayerEntity pl) || !pl.isUsingItem() || pl.getOffHandStack().getItem() != Items.SHIELD || ignoreShield.getValue()) {
                attack();
            }
            postAttack(blocking);
        }
    }

    private boolean haveWeapon() {
        return mc.player != null;
    }

    private int getPreferredAttackSlot() {
        if (mc.player == null) return -1;
        ElytraHelper helper = ElytraHelper.getInstance();
        int fwSlot = helper != null ? helper.findFireworkHotbarSlot() : -1;
        int current = mc.player.getInventory().selectedSlot;

        if (current == fwSlot && !canLeaveFireworkForAttack()) {
            return -1;
        }

        if (helper != null && helper.isValidLastSlot(helper.getSavedLastSlot())) {
            return helper.getSavedLastSlot();
        }
        if (auraInitialSlot >= 0 && auraInitialSlot <= 8 && auraInitialSlot != fwSlot) {
            return auraInitialSlot;
        }
        return current != fwSlot ? current : -1;
    }

    private boolean skipRayTraceCheck() {
        return rotationMode.getValue() == Mode.None || rayTrace.getValue() == RayTrace.OFF || rotationMode.is(Mode.Grim)
                || (rotationMode.is(Mode.Interact) && (interactTicks.getValue() <= 1
                || mc.world.getBlockCollisions(mc.player, mc.player.getBoundingBox().expand(-0.25, 0.0, -0.25).offset(0.0, 1.0, 0.0)).iterator().hasNext()));
    }
    private boolean shouldDoCrit() {
        if (mc.player == null || !smartCrit.getValue().isEnabled()) return false;
        if (mc.player.isOnGround() && !mc.player.isFallFlying()) return false;
        if (isCritRestricted()) return false;
        if (isAboveWater()) return false;
        if (mc.player.isFallFlying()) return true;
        float minFall = shouldRandomizeFallDistance() ? MathUtility.random(0.08f, 0.14f) : Math.max(0.08f, critFallDistance.getValue());
        return mc.player.fallDistance >= minFall && mc.player.getVelocity().y < -0.02;
    }

    private void applyVisibleSlotAndCritPrep(int slot) {
        if (mc.player == null) return;
        if (slot >= 0 && slot <= 8 && mc.player.getInventory().selectedSlot != slot) {
            mc.player.getInventory().selectedSlot = slot;
            if (mc.getNetworkHandler() != null) {
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
            }
        }
    }

    public boolean executeLegitFireworkAttack(int weaponSlot) {
        if (mc.player == null || mc.interactionManager == null || target == null) {
            return false;
        }
        if (!isCritReadyForAttack() || !isWithinStrictAttackRange(target)) {
            return false;
        }
        if (weaponSlot < 0 || weaponSlot > 8) {
            return false;
        }

        applyCritTapSprintReset();
        applyVisibleSlotAndCritPrep(weaponSlot);
        MovementUtility.releaseWasdForHit();

        boolean blocking = preAttack();
        boolean attacked = false;
        try {
            if (!(target instanceof PlayerEntity pl)
                    || !pl.isUsingItem()
                    || pl.getOffHandStack().getItem() != Items.SHIELD
                    || ignoreShield.getValue()) {
                mc.interactionManager.attackEntity(mc.player, target);
                swingHand();
                long cdMs = Math.max(50L, (long) (getAttackCooldownProgressPerTick() * attackCooldown.getValue() * 50.0f));
                aimDrift.markAttack(cdMs);
                hitTicks = Math.max(1, Math.min(getHitTicks(), 10));
                attacked = true;
            }
            postAttack(blocking);
        } finally {
            MovementUtility.restoreWasdAfterHit();
        }

        return attacked;
    }

    public void attack() {
        if (isLegitFireworkHandlingAttack()) {
            return;
        }
        if (target == null || !isCritReadyForAttack() || !isWithinStrictAttackRange(target)) {
            return;
        }

        int targetSlot = getPreferredAttackSlot();
        applyCritTapSprintReset();
        applyVisibleSlotAndCritPrep(targetSlot);
        MovementUtility.releaseWasdForHit();

        boolean blocking = preAttack();
        try {
            mc.interactionManager.attackEntity(mc.player, target);
            swingHand();
            long cdMs = Math.max(50L, (long) (getAttackCooldownProgressPerTick() * attackCooldown.getValue() * 50.0f));
            aimDrift.markAttack(cdMs);
            hitTicks = Math.max(1, Math.min(getHitTicks(), 10));
            postAttack(blocking);
        } finally {
            MovementUtility.restoreWasdAfterHit();
        }
    }

    private boolean preAttack() {
        boolean blocking = mc.player.isUsingItem() && mc.player.getActiveItem().getItem().getUseAction(mc.player.getActiveItem()) == UseAction.BLOCK;
        if (blocking && unpressShield.getValue()) {
            sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.RELEASE_USE_ITEM, BlockPos.ORIGIN, Direction.DOWN));
        }
        return blocking;
    }

    public void postAttack(boolean block) {
        if (block && unpressShield.getValue()) {
            sendSequencedPacket(id -> new PlayerInteractItemC2SPacket(Hand.OFF_HAND, id, rotationYaw, rotationPitch));
        }
    }

    public void resolvePlayers() {
        if (resolver.not(Resolver.Off)) {
            for (PlayerEntity player : mc.world.getPlayers()) {
                if (!(player instanceof OtherClientPlayerEntity)) continue;
                ((IOtherClientPlayerEntity) player).resolve(resolver.getValue());
            }
        }
    }

    public void restorePlayers() {
        if (resolver.not(Resolver.Off)) {
            for (PlayerEntity player : mc.world.getPlayers()) {
                if (!(player instanceof OtherClientPlayerEntity)) continue;
                ((IOtherClientPlayerEntity) player).releaseResolver();
            }
        }
    }

    public void handleKill() {
        if (target instanceof LivingEntity le && (le.getHealth() <= 0.0f || le.isDead())) {
            Managers.NOTIFICATION.publicity("Aura", ClientSettings.isRu() ? "Цель успешно нейтрализована!" : "Target successfully neutralized!", 3, Notification.Type.SUCCESS);
        }
    }

    private int getHitTicks() {
        return oldDelay.getValue().isEnabled()
                ? 1 + (int) (20.0f / MathUtility.random(minCPS.getValue(), maxCPS.getValue()))
                : (shouldRandomizeDelay() ? (int) MathUtility.random(11.0f, 13.0f) : attackTickLimit.getValue());
    }

    private boolean autoCrit() {
        if (mc.player == null) return false;
        if (shouldDoCrit()) return true;
        float minFallDist = shouldRandomizeFallDistance() ? MathUtility.random(0.08f, 0.14f) : Math.max(0.08f, critFallDistance.getValue());
        return critController.canCrit(
                hitTicks,
                pauseInInventory.getValue(),
                oldDelay.getValue().isEnabled(),
                attackCooldown.getValue(),
                getAttackCooldown(),
                smartCrit.getValue().isEnabled(),
                onlySpace.getValue(),
                autoJump.getValue(),
                shouldRandomizeFallDistance(),
                minFallDist,
                isAboveWater()
        );
    }

    private boolean shieldBreaker(boolean instant) {
        if (target == null || !isWithinStrictAttackRange(target)) return false;
        int axeSlot = InventoryUtility.getAxe().slot();
        if (axeSlot == -1) return false;
        if (!shieldBreaker.getValue()) return false;
        if (!(target instanceof PlayerEntity pl)) return false;
        if (!pl.isUsingItem() && !instant) return false;
        if (pl.getOffHandStack().getItem() != Items.SHIELD && pl.getMainHandStack().getItem() != Items.SHIELD)
            return false;

        int originalSlot = mc.player.getInventory().selectedSlot;

        if (axeSlot >= 9) {
            mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, axeSlot, originalSlot, SlotActionType.SWAP, mc.player);
            mc.interactionManager.attackEntity(mc.player, target);
            swingHand();
            mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, axeSlot, originalSlot, SlotActionType.SWAP, mc.player);
        } else {
            if (axeSlot != originalSlot) {
                mc.player.getInventory().selectedSlot = axeSlot;
                sendPacket(new UpdateSelectedSlotC2SPacket(axeSlot));
            }
            mc.interactionManager.attackEntity(mc.player, target);
            swingHand();
            if (axeSlot != originalSlot) {
                mc.player.getInventory().selectedSlot = originalSlot;
                sendPacket(new UpdateSelectedSlotC2SPacket(originalSlot));
            }
        }

        hitTicks = Math.min(getHitTicks(), 1);
        return true;
    }

    private void swingHand() {
        switch (attackHand.getValue()) {
            case OffHand -> mc.player.swingHand(Hand.OFF_HAND);
            case MainHand -> mc.player.swingHand(Hand.MAIN_HAND);
        }
    }

    public boolean isAboveWater() {
        return mc.player.isSubmergedInWater() || mc.world.getBlockState(BlockPos.ofFloored(mc.player.getPos().add(0.0, -0.4, 0.0))).getBlock() == Blocks.WATER;
    }

    public float getAttackCooldownProgressPerTick() {
        return (float) (1.0 / mc.player.getAttributeValue(EntityAttributes.GENERIC_ATTACK_SPEED) * (20.0 * ThunderHack.TICK_TIMER * (tpsSync.getValue() ? Managers.SERVER.getTPSFactor() : 1.0f)));
    }

    public float getAttackCooldown() {
        return MathHelper.clamp(((float) ((ILivingEntity) mc.player).getLastAttackedTicks() + attackBaseTime.getValue()) / getAttackCooldownProgressPerTick(), 0.0F, 1.0F);
    }

    public void calcRotations(boolean ready) {
        if (target == null || mc.player == null) {
            return;
        }
        aimController.updateFrameDelta(Render3DEngine.getTickDelta());

        Vec3d rawTargetVec;
        boolean inFront = isInFrontOf(target);

        if (predict.getValue()) {
            double dist = mc.player.distanceTo(target);
            float factor = (float) MathHelper.clamp(dist * 0.08f * predictMultiplier.getValue(), 0.5f, 8.0f);
            Vec3d vel = target.getVelocity();
            Vec3d delta = new Vec3d(
                    (target.getX() - target.prevX) * 0.65 + vel.x * 0.35,
                    (target.getY() - target.prevY) * 0.50 + vel.y * 0.50,
                    (target.getZ() - target.prevZ) * 0.65 + vel.z * 0.35
            );
            Vec3d baseCenter = target.getPos().add(0.0, target.getEyeHeight(target.getPose()) * 0.65, 0.0);
            rawTargetVec = baseCenter.add(delta.multiply(factor));
        } else {
            rawTargetVec = getLegitLook(target);
        }

        float driftSpread = inFront ? 0.25f : 0.65f;
        Vec3d targetVec = aimDrift.update(target, driftSpread, 0.06f, rawTargetVec);

        if (target instanceof LivingEntity livingTarget && !mc.player.isFallFlying()) {
            boolean playerGliding = mc.player.isFallFlying();
            boolean targetGliding = livingTarget.isFallFlying();
            boolean chaseActive = elytra.getValue() && playerGliding && targetGliding;
            Vec2f viewAngles = new Vec2f(livingTarget.getYaw(), livingTarget.getPitch());
            double gravity = livingTarget.getFinalGravity();
            aimController.buildAimFrame(
                    livingTarget,
                    mc.player.getEyePos(),
                    rotationYaw,
                    rotationPitch,
                    viewAngles,
                    gravity,
                    playerGliding,
                    elytraTarget.getValue(),
                    chaseActive,
                    resolvedBox != null ? resolvedBox.getCenter() : null,
                    mc.player.handSwinging,
                    driftSpread,
                    0.06f,
                    predictMultiplier.getValue(),
                    ready && !inFront,
                    lookingAtHitbox,
                    AuraAimController.UpdateMode.TICK
            );
        }

        float[] aim = PlayerManager.calcAngle(targetVec);
        float targetYaw = aim[0];
        float targetPitch = aim[1];

        if (ready && !inFront) {
            float snapBlend = 0.38f;
            targetYaw = MathHelper.lerpAngleDegrees(snapBlend, rotationYaw, targetYaw);
            targetPitch = MathHelper.lerp(snapBlend, rotationPitch, targetPitch);
        }

        float yawDiff = MathHelper.wrapDegrees(targetYaw - rotationYaw);
        float pitchDiff = targetPitch - rotationPitch;

        float baseYawStep = MathUtility.random(minYawStep.getValue().floatValue(), maxYawStep.getValue().floatValue());
        if (inFront) {
            baseYawStep *= 0.85f;
        }
        if (accelerateOnHit.getValue() == AccelerateOnHit.Yaw || accelerateOnHit.getValue() == AccelerateOnHit.Both) {
            if (hitTicks > 0) {
                baseYawStep *= 1.25f;
            }
        }

        float clampedYaw = MathHelper.clamp(yawDiff, -baseYawStep, baseYawStep);
        rotationYaw = MathHelper.wrapDegrees(rotationYaw + clampedYaw);

        float pitchStep = ready ? Math.max(aimedPitchStep.getValue(), maxPitchStep.getValue() * 0.6f) : maxPitchStep.getValue();
        if (accelerateOnHit.getValue() == AccelerateOnHit.Pitch || accelerateOnHit.getValue() == AccelerateOnHit.Both) {
            if (hitTicks > 0) {
                pitchStep *= pitchAccelerate.getValue();
            }
        }
        pitchAcceleration = MathHelper.clamp(pitchAcceleration * pitchAccelerate.getValue(), 1.0f, 3.0f);
        float clampedPitch = MathHelper.clamp(pitchDiff, -pitchStep, pitchStep);
        rotationPitch = MathHelper.clamp(rotationPitch + clampedPitch, -90.0f, 90.0f);

        if (mc.player.age != 0 && target instanceof LivingEntity livingTarget) {
            lookingAtHitbox = aimController.checkLineOfSight(
                    mc.player.age,
                    rotationYaw,
                    rotationPitch,
                    getRange(),
                    livingTarget,
                    getWallRange() > 0.0f,
                    resolvedBox != null ? resolvedBox : livingTarget.getBoundingBox(),
                    (yaw, pitch, reach, ent, ignoreWalls, box) ->
                            Managers.PLAYER.checkRtx(yaw, pitch, getRange(), getWallRange(), rayTrace.getValue())
            );
        } else {
            lookingAtHitbox = Managers.PLAYER.checkRtx(rotationYaw, rotationPitch, getRange(), getWallRange(), rayTrace.getValue());
        }

        if (ModuleManager.rotations != null && rotationMode.getValue() != Mode.None) {
            ModuleManager.rotations.syncFromAura(rotationYaw, baseYawStep);
        }
        if (visualTurn.getValue() && mc.player != null) {
            mc.player.setYaw(rotationYaw);
            mc.player.setPitch(rotationPitch);
        }
    }

    private boolean isInFrontOf(Entity entity) {
        if (mc.player == null || entity == null) {
            return false;
        }
        Vec3d toPlayer = new Vec3d(mc.player.getX() - entity.getX(), 0.0, mc.player.getZ() - entity.getZ());
        if (toPlayer.lengthSquared() < 1.0E-6) {
            return true;
        }
        toPlayer = toPlayer.normalize();

        Vec3d forward = new Vec3d(entity.getRotationVector().x, 0.0, entity.getRotationVector().z);
        if (forward.lengthSquared() < 1.0E-6) {
            forward = new Vec3d(entity.getX() - entity.prevX, 0.0, entity.getZ() - entity.prevZ);
        }
        if (forward.lengthSquared() < 1.0E-6) {
            return false;
        }
        forward = forward.normalize();

        return forward.dotProduct(toPlayer) > 0.35;
    }
    @EventHandler
    public void onUpdate(PlayerUpdateEvent e) {
        if (critController.shouldBlockDoubleJumpFlight() && mc.player != null) {
            critController.shouldBlockDoubleJumpFlight();
        }

        if (mc.world != lastWorld) {
            target = null;
            lastTargetDist = 0.0;
            releaseCritTapSprintLock();
            aimController.reset();
            critController.reset();
            lastWorld = mc.world;
        }
        if (!pauseTimer.passedMs(1000L)) {
            return;
        }
        if (mc.player.isUsingItem() && pauseWhileEating.getValue()) {
            return;
        }
        if (pauseBaritone.getValue() && ThunderHack.baritone) {
            boolean isTargeted = target != null;
            if (isTargeted && !wasTargeted) {
                BaritoneAPI.getProvider().getPrimaryBaritone().getCommandManager().execute("pause");
                wasTargeted = true;
            } else if (!isTargeted && wasTargeted) {
                BaritoneAPI.getProvider().getPrimaryBaritone().getCommandManager().execute("resume");
                wasTargeted = false;
            }
        }
        resolvePlayers();
        auraLogic();
        restorePlayers();
        if (hitTicks > 0) {
            hitTicks--;
        }
    }

    @EventHandler
    public void onSync(EventSync e) {
        if (!pauseTimer.passedMs(1000L)) {
            return;
        }
        if (mc.player.isUsingItem() && pauseWhileEating.getValue()) {
            return;
        }
        if (!haveWeapon()) {
            return;
        }
        if (target != null && rotationMode.getValue() != Mode.None && rotationMode.getValue() != Mode.Grim) {
            mc.player.setYaw(rotationYaw);
            mc.player.setPitch(rotationPitch);
        } else {
            rotationYaw = mc.player.getYaw();
            rotationPitch = mc.player.getPitch();
        }
        if (oldDelay.getValue().isEnabled() && minCPS.getValue() > maxCPS.getValue()) {
            minCPS.setValue(maxCPS.getValue());
        }
    }

    @EventHandler
    public void onPacketSend(@NotNull PacketEvent.Send e) {
        if (e.getPacket() instanceof PlayerInteractEntityC2SPacket pie && Criticals.getInteractType(pie) != Criticals.InteractType.ATTACK && target != null) {
            e.cancel();
        }
    }

    @EventHandler
    public void onPacketReceive(@NotNull PacketEvent.Receive e) {
        if (e.getPacket() instanceof EntityStatusS2CPacket status && status.getStatus() == 30 && status.getEntity(mc.world) != null && target != null && status.getEntity(mc.world) == target) {
            Managers.NOTIFICATION.publicity("Aura", ClientSettings.isRu() ? "Успешно сломали щит игроку " + target.getName().getString() : "Succesfully destroyed " + target.getName().getString() + "'s shield", 2, Notification.Type.SUCCESS);
        }
        if (e.getPacket() instanceof PlayerPositionLookS2CPacket && tpDisable.getValue()) {
            disable(ClientSettings.isRu() ? "Отключаю из-за телепортации!" : "Disabling due to tp!");
        }
        if (e.getPacket() instanceof EntityStatusS2CPacket pac && pac.getStatus() == 3 && pac.getEntity(mc.world) == mc.player && deathDisable.getValue()) {
            disable(ClientSettings.isRu() ? "Отключаю из-за смерти!" : "Disabling due to death!");
        }
    }

    @Override
    public void onEnable() {
        target = null;
        critTapSprintLocked = false;
        lastTargetDist = 0.0;
        lookingAtHitbox = false;
        rotationPoint = Vec3d.ZERO;
        rotationMotion = Vec3d.ZERO;
        rotationYaw = mc.player.getYaw();
        rotationPitch = mc.player.getPitch();
        aimController.reset();
        critController.reset();
        if (ModuleManager.rotations != null) {
            ModuleManager.rotations.resetAuraSync();
        }
        delayTimer.reset();

        if (mc.player != null) {
            ElytraHelper helper = ElytraHelper.getInstance();
            int fwSlot = helper != null ? helper.findFireworkHotbarSlot() : -1;
            int currentSlot = mc.player.getInventory().selectedSlot;
            auraInitialSlot = (currentSlot != fwSlot) ? currentSlot : (helper != null ? helper.getSavedLastSlot() : -1);
        }
    }

    @Override
    public void onRender3D(MatrixStack stack) {
        if (!haveWeapon() || target == null) {
            return;
        }
        if ((resolver.is(Resolver.BackTrack) || resolverVisualisation.getValue()) && resolvedBox != null) {
            Render3DEngine.OUTLINE_QUEUE.add(new Render3DEngine.OutlineAction(resolvedBox, HudEditor.getColor(0), 1.0f));
        }
        switch (esp.getValue()) {
            case CelkaPasta -> Render3DEngine.drawOldTargetEsp(stack, target);
            case NurikZapen -> CaptureMark.render(target);
            case ThunderHackV2 -> Render3DEngine.renderGhosts(espLength.getValue(), espFactor.getValue(), espShaking.getValue(), espAmplitude.getValue(), target);
            case ThunderHack -> Render3DEngine.drawTargetEsp(stack, target);
        }
        if (clientLook.getValue() && rotationMode.getValue() != Mode.None) {
            mc.player.setYaw((float) Render2DEngine.interpolate(mc.player.prevYaw, rotationYaw, Render3DEngine.getTickDelta()));
            mc.player.setPitch((float) Render2DEngine.interpolate(mc.player.prevPitch, rotationPitch, Render3DEngine.getTickDelta()));
        }
    }

    @Override
    public void onDisable() {
        target = null;
        lastTargetDist = 0.0;
        releaseCritTapSprintLock();
        MovementUtility.restoreWasdAfterHit();
        aimController.reset();
        critController.reset();
        if (ModuleManager.rotations != null) {
            ModuleManager.rotations.resetAuraSync();
        }
    }
    public float getSquaredRotateDistance() {
        float aimDst = Math.min(15.0f, aimRange.getValue());
        float dst = Math.max(getRange(), aimDst);
        return dst * dst;
    }

    public Vec3d getLegitLook(Entity target) {
        float minMotionXZ = 0.003f;
        float maxMotionXZ = 0.03f;
        float minMotionY = 0.001f;
        float maxMotionY = 0.03f;
        double lenghtX = target.getBoundingBox().getLengthX();
        double lenghtY = target.getBoundingBox().getLengthY();
        double lenghtZ = target.getBoundingBox().getLengthZ();
        if (rotationMotion.equals(Vec3d.ZERO)) {
            rotationMotion = new Vec3d(MathUtility.random(-0.05f, 0.05f), MathUtility.random(-0.05f, 0.05f), MathUtility.random(-0.05f, 0.05f));
        }
        rotationPoint = rotationPoint.add(rotationMotion);
        if (rotationPoint.x >= (lenghtX - 0.05) / 2.0) {
            rotationMotion = new Vec3d(-MathUtility.random(minMotionXZ, maxMotionXZ), rotationMotion.getY(), rotationMotion.getZ());
        }
        if (rotationPoint.y >= lenghtY) {
            rotationMotion = new Vec3d(rotationMotion.getX(), -MathUtility.random(minMotionY, maxMotionY), rotationMotion.getZ());
        }
        if (rotationPoint.z >= (lenghtZ - 0.05) / 2.0) {
            rotationMotion = new Vec3d(rotationMotion.getX(), rotationMotion.getY(), -MathUtility.random(minMotionXZ, maxMotionXZ));
        }
        if (rotationPoint.x <= -(lenghtX - 0.05) / 2.0) {
            rotationMotion = new Vec3d(MathUtility.random(minMotionXZ, 0.03f), rotationMotion.getY(), rotationMotion.getZ());
        }
        if (rotationPoint.y <= 0.05) {
            rotationMotion = new Vec3d(rotationMotion.getX(), MathUtility.random(minMotionY, maxMotionY), rotationMotion.getZ());
        }
        if (rotationPoint.z <= -(lenghtZ - 0.05) / 2.0) {
            rotationMotion = new Vec3d(rotationMotion.getX(), rotationMotion.getY(), MathUtility.random(minMotionXZ, maxMotionXZ));
        }
        rotationPoint = rotationPoint.add(MathUtility.random(-0.03f, 0.03f), 0.0, MathUtility.random(-0.03f, 0.03f));
        if (!mc.player.canSee(target) && Objects.requireNonNull(wallsBypass.getValue()) == WallsBypass.V1) {
            return target.getPos().add(MathUtility.random(-0.15, 0.15), lenghtY, MathUtility.random(-0.15, 0.15));
        }
        if (!Managers.PLAYER.checkRtx(rotationYaw, rotationPitch, getRange(), getWallRange(), rayTrace.getValue())) {
            float[] rotation1 = PlayerManager.calcAngle(target.getPos().add(0.0, target.getEyeHeight(target.getPose()) / 2.0f, 0.0));
            if (PlayerUtility.squaredDistanceFromEyes(target.getPos().add(0.0, target.getEyeHeight(target.getPose()) / 2.0f, 0.0)) <= getEffectiveAttackRange() * getEffectiveAttackRange()
                    && Managers.PLAYER.checkRtx(rotation1[0], rotation1[1], getRange(), 0.0f, rayTrace.getValue())) {
                rotationPoint = new Vec3d(MathUtility.random(-0.1f, 0.1f), target.getEyeHeight(target.getPose()) / MathUtility.random(1.8f, 2.5f), MathUtility.random(-0.1f, 0.1f));
            } else {
                float halfBox = (float) (lenghtX / 2.0);
                for (float x1 = -halfBox; x1 <= halfBox; x1 += 0.05f) {
                    for (float z1 = -halfBox; z1 <= halfBox; z1 += 0.05f) {
                        for (float y1 = 0.05f; y1 <= target.getBoundingBox().getLengthY(); y1 += 0.15f) {
                            Vec3d v1 = new Vec3d(target.getX() + x1, target.getY() + y1, target.getZ() + z1);
                            if (PlayerUtility.squaredDistanceFromEyes(v1) > getEffectiveAttackRange() * getEffectiveAttackRange()) continue;
                            float[] rotation = PlayerManager.calcAngle(v1);
                            if (Managers.PLAYER.checkRtx(rotation[0], rotation[1], getRange(), 0.0f, rayTrace.getValue())) {
                                rotationPoint = new Vec3d(x1, y1, z1);
                                break;
                            }
                        }
                    }
                }
            }
        }
        return target.getPos().add(rotationPoint);
    }

    public boolean isInRange(Entity target) {
        if (mc.player == null || target == null || !target.isAlive() || target.isRemoved()) {
            return false;
        }
        double maxSq = getSquaredRotateDistance();
        Vec3d aimPos = target.getPos().add(0.0, target.getEyeHeight(target.getPose()) * 0.65, 0.0);
        if (PlayerUtility.squaredDistanceFromEyes(aimPos) <= maxSq) {
            return true;
        }
        return mc.player.squaredDistanceTo(target) <= maxSq;
    }

    private void updateTarget() {
        if (lockTarget.getValue() && target != null && !skipEntity(target) && sort.getValue() != Sort.FOV) {
            return;
        }
        Entity candidat = findTarget();
        if (target == null || !lockTarget.getValue() || sort.getValue() == Sort.FOV) {
            target = candidat;
        }
        if (candidat instanceof ProjectileEntity) {
            target = candidat;
        }
        if (target != null && skipEntity(target)) {
            target = null;
        }
    }

    public Entity findTarget() {
        CopyOnWriteArrayList<LivingEntity> first_stage = new CopyOnWriteArrayList<>();
        for (Entity ent : mc.world.getEntities()) {
            if ((ent instanceof ShulkerBulletEntity || ent instanceof FireballEntity) && ent.isAlive() && isInRange(ent) && Projectiles.getValue()) {
                return ent;
            }
            if (skipEntity(ent) || !(ent instanceof LivingEntity)) continue;
            first_stage.add((LivingEntity) ent);
        }
        return switch (sort.getValue()) {
            case LowestDistance -> first_stage.stream().min(Comparator.comparing(e -> mc.player.squaredDistanceTo(e.getPos()))).orElse(null);
            case HighestDistance -> first_stage.stream().max(Comparator.comparing(e -> mc.player.squaredDistanceTo(e.getPos()))).orElse(null);
            case FOV -> first_stage.stream().min(Comparator.comparing(this::getFOVAngle)).orElse(null);
            case LowestHealth -> first_stage.stream().min(Comparator.comparing(e -> e.getHealth() + e.getAbsorptionAmount())).orElse(null);
            case HighestHealth -> first_stage.stream().max(Comparator.comparing(e -> e.getHealth() + e.getAbsorptionAmount())).orElse(null);
            case LowestDurability -> first_stage.stream().min(Comparator.comparing(e -> {
                float v = 0.0f;
                for (ItemStack armor : e.getArmorItems()) {
                    if (armor == null || armor.getItem().equals(Items.AIR)) continue;
                    v += (float) (armor.getMaxDamage() - armor.getDamage()) / (float) armor.getMaxDamage();
                }
                return v;
            })).orElse(null);
            case HighestDurability -> first_stage.stream().max(Comparator.comparing(e -> {
                float v = 0.0f;
                for (ItemStack armor : e.getArmorItems()) {
                    if (armor == null || armor.getItem().equals(Items.AIR)) continue;
                    v += (float) (armor.getMaxDamage() - armor.getDamage()) / (float) armor.getMaxDamage();
                }
                return v;
            })).orElse(null);
        };
    }

    private boolean skipEntity(Entity entity) {
        if (isBullet(entity)) {
            return false;
        }
        if (!(entity instanceof LivingEntity ent)) {
            return true;
        }
        if (ent.isDead() || !entity.isAlive() || entity.isRemoved() || entity.getWorld() != mc.world) {
            return true;
        }
        if (entity instanceof ArmorStandEntity || entity instanceof CatEntity) {
            return true;
        }
        if (skipNotSelected(entity)) {
            return true;
        }
        if (!InteractionUtility.isVecInFOV(ent.getPos(), fov.getValue())) {
            return true;
        }
        if (entity instanceof PlayerEntity player) {
            if (ModuleManager.antiBot.isEnabled() && AntiBot.bots.contains(entity)) {
                return true;
            }
            if (player == mc.player || Managers.FRIEND.isFriend(player)) {
                return true;
            }
            if (player.isCreative() && ignoreCreative.getValue()) {
                return true;
            }
            if (player.getArmor() == 0 && ignoreNaked.getValue()) {
                return true;
            }
            if (player.isInvisible() && ignoreInvisible.getValue()) {
                return true;
            }
            if (player.getTeamColorValue() == mc.player.getTeamColorValue() && ignoreTeam.getValue() && mc.player.getTeamColorValue() != 0xFFFFFF) {
                return true;
            }
        }
        return !isInRange(entity) || (entity.hasCustomName() && ignoreNamed.getValue());
    }

    private boolean isBullet(Entity entity) {
        return (entity instanceof ShulkerBulletEntity || entity instanceof FireballEntity)
                && entity.isAlive()
                && PlayerUtility.squaredDistanceFromEyes(entity.getPos()) < getSquaredRotateDistance()
                && Projectiles.getValue();
    }

    private boolean skipNotSelected(Entity entity) {
        if (entity instanceof SlimeEntity && !Slimes.getValue()) {
            return true;
        }
        if (entity instanceof HostileEntity he) {
            if (!hostiles.getValue()) {
                return true;
            }
            if (onlyAngry.getValue()) {
                return !he.isAngryAt(mc.player);
            }
        }
        if (entity instanceof PlayerEntity && !Players.getValue()) {
            return true;
        }
        if (entity instanceof VillagerEntity && !Villagers.getValue()) {
            return true;
        }
        if (entity instanceof MobEntity && !Mobs.getValue()) {
            return true;
        }
        return entity instanceof AnimalEntity && !Animals.getValue();
    }

    private float getFOVAngle(@NotNull LivingEntity e) {
        double difX = e.getX() - mc.player.getX();
        double difZ = e.getZ() - mc.player.getZ();
        float yaw = (float) MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(difZ, difX)) - 90.0);
        return Math.abs(yaw - MathHelper.wrapDegrees(mc.player.getYaw()));
    }

    public void pause() {
        pauseTimer.reset();
    }

    private boolean shouldRandomizeDelay() {
        return randomHitDelay.getValue() && (mc.player.isOnGround() || mc.player.fallDistance < 0.12f || mc.player.isSwimming() || mc.player.isFallFlying());
    }

    private boolean shouldRandomizeFallDistance() {
        return randomHitDelay.getValue() && !shouldRandomizeDelay();
    }

    public enum WallsBypass {
        Off, V1, V2
    }

    public enum Mode {
        Interact, Track, Grim, None
    }

    public enum Switch {
        Normal, None, Silent
    }

    public enum ESP {
        Off, ThunderHack, NurikZapen, CelkaPasta, ThunderHackV2
    }

    public enum Sort {
        LowestDistance, HighestDistance, LowestHealth, HighestHealth, LowestDurability, HighestDurability, FOV
    }

    public enum RayTrace {
        OFF, OnlyTarget, AllEntities
    }

    public enum AttackHand {
        MainHand, OffHand, None
    }

    public enum Resolver {
        Off, Advantage, Predictive, BackTrack
    }

    public enum AccelerateOnHit {
        Off, Yaw, Pitch, Both
    }

    public static class Position {
        private double x;
        private double y;
        private double z;
        private int ticks;

        public Position(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public boolean shouldRemove() {
            return ticks++ > ModuleManager.aura.backTicks.getValue();
        }

        public double getX() {
            return x;
        }

        public double getY() {
            return y;
        }

        public double getZ() {
            return z;
        }
    }
}
