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
import thunder.hack.core.Core;
import thunder.hack.core.Managers;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.core.manager.player.PlayerManager;
import thunder.hack.events.impl.EventSync;
import thunder.hack.events.impl.PacketEvent;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.client.ClientSettings;
import thunder.hack.features.modules.client.HudEditor;
import thunder.hack.gui.notification.Notification;
import thunder.hack.injection.accesors.ILivingEntity;
import thunder.hack.setting.Setting;
import thunder.hack.setting.impl.BooleanSettingGroup;
import thunder.hack.setting.impl.SettingGroup;
import thunder.hack.utility.Timer;
import thunder.hack.utility.interfaces.IOtherClientPlayerEntity;
import thunder.hack.utility.math.AimDrift;
import thunder.hack.utility.math.MathUtility;
import thunder.hack.utility.player.InteractionUtility;
import thunder.hack.utility.player.InventoryUtility;
import thunder.hack.utility.player.PlayerUtility;
import thunder.hack.utility.player.SearchInvResult;
import thunder.hack.utility.render.Render2DEngine;
import thunder.hack.utility.render.Render3DEngine;
import thunder.hack.utility.render.animation.CaptureMark;

import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public class Aura extends Module {
    public final Setting<Float> attackRange = new Setting<>("Range", 3.1f, 1.0f, 6.0f);
    public final Setting<Float> wallRange = new Setting<>("ThroughWallsRange", 3.1f, 0.0f, 6.0f);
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
    public final Setting<Float> aimRange = new Setting<>("AimRange", 3.1f, 0.0f, 6.0f).addToGroup(advanced);
    public final Setting<Boolean> randomHitDelay = new Setting<>("RandomHitDelay", false).addToGroup(advanced);
    public final Setting<Boolean> pauseInInventory = new Setting<>("PauseInInventory", true).addToGroup(advanced);
    public final Setting<Boolean> dropSprint = new Setting<>("DropSprint", true).addToGroup(advanced);
    public final Setting<Boolean> returnSprint = new Setting<>("ReturnSprint", true, v -> dropSprint.getValue()).addToGroup(advanced);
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
    private int stealthWTapTicks = 0;
    private boolean stealthWTapEngaged = false;
    private final Timer delayTimer = new Timer();
    private final Timer pauseTimer = new Timer();
    private final AimDrift aimDrift = new AimDrift();
    private World lastWorld;
    public Box resolvedBox;
    static boolean wasTargeted = false;

    public Aura() {
        super("Aura", Category.COMBAT);
    }
        private float getRange() {
        return elytra.getValue() && mc.player.isFallFlying() ? elytraAttackRange.getValue() : attackRange.getValue();
    }

    private float getWallRange() {
        return elytra.getValue() && mc.player != null && mc.player.isFallFlying() ? elytraWallRange.getValue() : wallRange.getValue();
    }

    public void auraLogic() {
        if (!haveWeapon()) {
            target = null;
            return;
        }
        handleKill();
        updateTarget();
        if (target == null) {
            return;
        }
        if (!mc.options.jumpKey.isPressed() && mc.player.isOnGround() && autoJump.getValue() && smartCrit.getValue().isEnabled()) {
            if (isInRange(target) && getAttackCooldown() > 0.85f) {
                mc.player.jump();
            }
        }
        boolean readyForAttack;
        if (grimRayTrace.getValue()) {
            readyForAttack = (lookingAtHitbox || skipRayTraceCheck());
            calcRotations(autoCrit());
        } else {
            calcRotations(autoCrit());
            readyForAttack = (lookingAtHitbox || skipRayTraceCheck());
        }
        boolean cooldownReady = oldDelay.getValue().isEnabled()
                ? hitTicks <= 0
                : (getAttackCooldown() >= attackCooldown.getValue() && hitTicks <= 0);

        if (readyForAttack && cooldownReady) {
            if (shieldBreaker(false)) {
                return;
            }
            boolean[] playerState = preAttack();
            if (!(target instanceof PlayerEntity pl) || !pl.isUsingItem() || pl.getOffHandStack().getItem() != Items.SHIELD || ignoreShield.getValue()) {
                attack();
            }
            postAttack(playerState[0], playerState[1]);
        }
    }

    private boolean haveWeapon() {
        Item handItem = mc.player.getMainHandStack().getItem();
        if (onlyWeapon.getValue()) {
            if (switchMode.getValue() == Switch.None) {
                return handItem instanceof SwordItem || handItem instanceof AxeItem || handItem instanceof TridentItem;
            }
            return InventoryUtility.getSwordHotBar().found() || InventoryUtility.getAxeHotBar().found();
        }
        return true;
    }

    private boolean skipRayTraceCheck() {
        return rotationMode.getValue() == Mode.None || rayTrace.getValue() == RayTrace.OFF || rotationMode.is(Mode.Grim)
                || (rotationMode.is(Mode.Interact) && (interactTicks.getValue() <= 1
                || mc.world.getBlockCollisions(mc.player, mc.player.getBoundingBox().expand(-0.25, 0.0, -0.25).offset(0.0, 1.0, 0.0)).iterator().hasNext()));
    }

    public void attack() {
        int prevSlot = switchMethod();
        mc.interactionManager.attackEntity(mc.player, target);
        swingHand();
        triggerStealthWTap();
        hitTicks = Math.max(1, Math.min(getHitTicks(), 10));
        if (prevSlot != -1) {
            if (switchMode.getValue() == Switch.Silent) {
                InventoryUtility.switchToSilent(prevSlot);
            } else {
                InventoryUtility.switchTo(prevSlot);
            }
        }
    }

    private void triggerStealthWTap() {
        if (mc.player == null || target == null)
            return;
        if (!mc.player.isOnGround() || !mc.player.isSprinting() || mc.player.isSneaking())
            return;
        if (mc.player.squaredDistanceTo(target) > 6.2)
            return;
        if (MathUtility.random(0f, 1f) > 0.22f)
            return;

        stealthWTapTicks = 1;
        stealthWTapEngaged = true;
    }

    private boolean @NotNull [] preAttack() {
        boolean blocking = mc.player.isUsingItem() && mc.player.getActiveItem().getItem().getUseAction(mc.player.getActiveItem()) == UseAction.BLOCK;
        if (blocking && unpressShield.getValue()) {
            sendPacket(new PlayerActionC2SPacket(PlayerActionC2SPacket.Action.RELEASE_USE_ITEM, BlockPos.ORIGIN, Direction.DOWN));
        }
        boolean sprint = dropSprint.getValue() && Core.serverSprint;
        if (sprint) {
            disableSprint();
        }
        return new boolean[]{blocking, sprint};
    }

    public void postAttack(boolean block, boolean sprint) {
        if (sprint && returnSprint.getValue() && dropSprint.getValue()) {
            enableSprint();
        }
        if (block && unpressShield.getValue()) {
            sendSequencedPacket(id -> new PlayerInteractItemC2SPacket(Hand.OFF_HAND, id, rotationYaw, rotationPitch));
        }
    }

    private void disableSprint() {
        if (!dropSprint.getValue()) return;
        mc.player.setSprinting(false);
        mc.options.sprintKey.setPressed(false);
    }

    private void enableSprint() {
        if (!dropSprint.getValue() || !returnSprint.getValue()) return;
        if (mc.player.input.movementForward <= 0 || mc.player.hasStatusEffect(StatusEffects.BLINDNESS) || mc.player.isSneaking())
            return;
        mc.player.setSprinting(true);
        mc.options.sprintKey.setPressed(true);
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

    private int switchMethod() {
        int prevSlot = -1;
        SearchInvResult swordResult = InventoryUtility.getSwordHotBar();
        if (swordResult.found() && switchMode.getValue() != Switch.None) {
            if (switchMode.getValue() == Switch.Silent) {
                prevSlot = mc.player.getInventory().selectedSlot;
                swordResult.switchToSilent();
            } else {
                swordResult.switchTo();
            }
        }
        return prevSlot;
    }

    private int getHitTicks() {
        return oldDelay.getValue().isEnabled()
                ? 1 + (int) (20.0f / MathUtility.random(minCPS.getValue(), maxCPS.getValue()))
                : (shouldRandomizeDelay() ? (int) MathUtility.random(11.0f, 13.0f) : attackTickLimit.getValue());
    }

    private boolean autoCrit() {
        boolean reasonForSkipCrit =
                !smartCrit.getValue().isEnabled()
                        || mc.player.getAbilities().flying
                        || (mc.player.isFallFlying() || ModuleManager.elytraPlus.isEnabled())
                        || mc.player.hasStatusEffect(StatusEffects.BLINDNESS)
                        || mc.player.hasStatusEffect(StatusEffects.SLOW_FALLING)
                        || Managers.PLAYER.isInWeb();

        if (hitTicks > 0)
            return false;

        if (pauseInInventory.getValue() && Managers.PLAYER.inInventory)
            return false;

        if (getAttackCooldown() < attackCooldown.getValue() && !oldDelay.getValue().isEnabled())
            return false;

        boolean mergeWithTargetStrafe = !ModuleManager.targetStrafe.isEnabled() || !ModuleManager.targetStrafe.jump.getValue();
        boolean mergeWithSpeed = !ModuleManager.speed.isEnabled() || mc.player.isOnGround();

        if (!mc.options.jumpKey.isPressed() && mergeWithTargetStrafe && mergeWithSpeed && !onlySpace.getValue() && !autoJump.getValue())
            return true;

        if (mc.player.isInLava() || mc.player.isSubmergedInWater())
            return true;

        if (!mc.options.jumpKey.isPressed() && isAboveWater())
            return true;

        if (reasonForSkipCrit)
            return true;

        if (mc.player.isOnGround())
            return false;

        float fallDist = mc.player.fallDistance;
        float minFallDist = shouldRandomizeFallDistance() ? MathUtility.random(0.08f, 0.14f) : critFallDistance.getValue();
        return mc.player.getVelocity().y < 0.0 && fallDist > minFallDist;
    }

    private boolean shieldBreaker(boolean instant) {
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
      private boolean isInFrontOfTarget(Entity entity) {
        if (mc.player == null || entity == null) return false;
        Vec3d toPlayer = new Vec3d(mc.player.getX() - entity.getX(), 0.0, mc.player.getZ() - entity.getZ());
        if (toPlayer.lengthSquared() < 1.0E-6) return true;
        toPlayer = toPlayer.normalize();

        Vec3d forward = new Vec3d(entity.getRotationVector().x, 0.0, entity.getRotationVector().z);
        if (forward.lengthSquared() < 1.0E-6) {
            forward = new Vec3d(entity.getX() - entity.prevX, 0.0, entity.getZ() - entity.prevZ);
        }
        if (forward.lengthSquared() < 1.0E-6) return false;
        forward = forward.normalize();

        return forward.dotProduct(toPlayer) > 0.35;
    }

    private Vec3d computeAimPoint(Entity currentTarget, boolean inFront) {
        double centerY = currentTarget.getY() + (currentTarget.getEyeHeight(currentTarget.getPose()) * 0.65);
        if (inFront) {
            return new Vec3d(currentTarget.getX(), centerY, currentTarget.getZ());
        }
        if (predict.getValue()) {
            double motionX = currentTarget.getX() - currentTarget.prevX;
            double motionY = currentTarget.getY() - currentTarget.prevY;
            double motionZ = currentTarget.getZ() - currentTarget.prevZ;
            return new Vec3d(
                    currentTarget.getX() + motionX * predictMultiplier.getValue(),
                    currentTarget.getY() + motionY * predictMultiplier.getValue() + (currentTarget.getEyeHeight(currentTarget.getPose()) * 0.55),
                    currentTarget.getZ() + motionZ * predictMultiplier.getValue()
            );
        }
        return mc.player.isFallFlying()
                ? new Vec3d(currentTarget.getX(), centerY, currentTarget.getZ())
                : getLegitLook(currentTarget);
    }

    private void calcRotations(boolean ready) {
        if (ready) {
            trackticks = (mc.world.getBlockCollisions(mc.player, mc.player.getBoundingBox().expand(-0.25, 0.0, -0.25).offset(0.0, 1.0, 0.0)).iterator().hasNext() ? 1 : interactTicks.getValue());
        } else if (trackticks > 0) {
            trackticks--;
        }

        if (target == null)
            return;

        boolean inFront = isInFrontOfTarget(target);
        Vec3d targetVec = computeAimPoint(target, inFront);
        if (targetVec == null)
            return;

        float driftSpread = inFront ? 0.25f : 0.95f;
        float driftStep = inFront ? 0.10f : 0.08f;
        targetVec = aimDrift.update(target, driftSpread, driftStep, targetVec);

        pitchAcceleration = Managers.PLAYER.checkRtx(rotationYaw, rotationPitch, getRange() + aimRange.getValue(), getRange() + aimRange.getValue(), rayTrace.getValue())
                ? aimedPitchStep.getValue() : pitchAcceleration < maxPitchStep.getValue() ? pitchAcceleration * pitchAccelerate.getValue() : maxPitchStep.getValue();

        float wallOffset = (wallsBypass.is(WallsBypass.V2) && !ready && !mc.player.canSee(target)) ? 6.0f : 0f;
        double eyeY = mc.player.getPos().y + mc.player.getEyeHeight(mc.player.getPose());
        double diffX = targetVec.x - mc.player.getX();
        double diffY = targetVec.y - eyeY;
        double diffZ = targetVec.z - mc.player.getZ();
        double horizDist = Math.sqrt(diffX * diffX + diffZ * diffZ);

        float delta_yaw = MathHelper.wrapDegrees((float) MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0) - rotationYaw) + wallOffset;
        float delta_pitch = (float) (-Math.toDegrees(Math.atan2(diffY, horizDist))) - rotationPitch;

        boolean cooldownReady = oldDelay.getValue().isEnabled()
                ? hitTicks <= 0
                : (getAttackCooldown() >= attackCooldown.getValue() && hitTicks <= 0);
        boolean softSnapActive = ready && cooldownReady && !lookingAtHitbox;

        float yawStep = rotationMode.getValue() != Mode.Track
                ? 40f
                : MathUtility.random(Math.min(minYawStep.getValue(), 45), Math.min(maxYawStep.getValue(), 55));
        float pitchStep = rotationMode.getValue() != Mode.Track
                ? 22f
                : Managers.PLAYER.ticksElytraFlying > 5
                ? 40f
                : (Math.min(pitchAcceleration, 12f) + MathUtility.random(-0.6f, 0.6f));

        if (ready) {
            switch (accelerateOnHit.getValue()) {
                case Yaw -> yawStep = Math.max(yawStep, 50f);
                case Pitch -> pitchStep = Math.max(pitchStep, 20f);
                case Both -> {
                    yawStep = Math.max(yawStep, 50f);
                    pitchStep = Math.max(pitchStep, 20f);
                }
            }
        }

        if (softSnapActive) {
            yawStep = Math.max(yawStep, Math.min(Math.abs(delta_yaw) * 0.72f, 68f));
            pitchStep = Math.max(pitchStep, Math.min(Math.abs(delta_pitch) * 0.65f, 28f));
        }

        float deltaYaw = MathHelper.clamp(delta_yaw, -yawStep, yawStep);
        float deltaPitch = MathHelper.clamp(delta_pitch, -pitchStep, pitchStep);

        float newYaw = MathHelper.wrapDegrees(rotationYaw + deltaYaw);
        float newPitch = MathHelper.clamp(rotationPitch + deltaPitch, -90.0F, 90.0F);

        double gcdFix = Math.pow(mc.options.getMouseSensitivity().getValue() * 0.6 + 0.2, 3.0) * 1.2;

        if (trackticks > 0 || rotationMode.getValue() == Mode.Track) {
            rotationYaw = (float) (newYaw - MathHelper.wrapDegrees(newYaw - rotationYaw) % gcdFix);
            rotationPitch = (float) (newPitch - (newPitch - rotationPitch) % gcdFix);
        } else {
            rotationYaw = mc.player.getYaw();
            rotationPitch = mc.player.getPitch();
        }

        if (!rotationMode.is(Mode.Grim)) {
            ModuleManager.rotations.fixRotation = rotationYaw;
        }
        lookingAtHitbox = Managers.PLAYER.checkRtx(rotationYaw, rotationPitch, getRange(), getWallRange(), rayTrace.getValue());
        if (visualTurn.getValue()) {
            mc.player.headYaw = rotationYaw;
            mc.player.bodyYaw = rotationYaw;
        }
    }
        @EventHandler
    public void onUpdate(PlayerUpdateEvent e) {
        if (stealthWTapTicks > 0) {
            stealthWTapTicks--;
            if (stealthWTapEngaged && mc.player.input.movementForward > 0) {
                mc.player.input.movementForward *= 0.98f;
            }
            if (stealthWTapTicks == 0) {
                stealthWTapEngaged = false;
            }
        }

        if (mc.world != lastWorld) {
            target = null;
            aimDrift.reset();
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
        if (target != null && pullDown.getValue() && !mc.player.isOnGround() && (mc.player.hasStatusEffect(StatusEffects.JUMP_BOOST) || !onlyJumpBoost.getValue())) {
            mc.player.addVelocity(0.0, -Math.min(pullValue.getValue(), 3.5f) / 2200.0, 0.0);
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
        lookingAtHitbox = false;
        stealthWTapTicks = 0;
        stealthWTapEngaged = false;
        rotationPoint = Vec3d.ZERO;
        rotationMotion = Vec3d.ZERO;
        rotationYaw = mc.player.getYaw();
        rotationPitch = mc.player.getPitch();
        delayTimer.reset();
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
        aimDrift.reset();
        stealthWTapTicks = 0;
        stealthWTapEngaged = false;
    }

    public float getSquaredRotateDistance() {
        float dst = getRange();
        dst += aimRange.getValue();
        if (mc.player.isFallFlying() || (target instanceof PlayerEntity pl && pl.isFallFlying())) {
            dst += 45.0f;
        }
        if (ModuleManager.strafe.isEnabled()) {
            dst += 10.0f;
        }
        if (rotationMode.getValue() != Mode.Track || rayTrace.getValue() == RayTrace.OFF) {
            dst = getRange();
        }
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
            if (PlayerUtility.squaredDistanceFromEyes(target.getPos().add(0.0, target.getEyeHeight(target.getPose()) / 2.0f, 0.0)) <= attackRange.getPow2Value()
                    && Managers.PLAYER.checkRtx(rotation1[0], rotation1[1], getRange(), 0.0f, rayTrace.getValue())) {
                rotationPoint = new Vec3d(MathUtility.random(-0.1f, 0.1f), target.getEyeHeight(target.getPose()) / MathUtility.random(1.8f, 2.5f), MathUtility.random(-0.1f, 0.1f));
            } else {
                float halfBox = (float) (lenghtX / 2.0);
                for (float x1 = -halfBox; x1 <= halfBox; x1 += 0.05f) {
                    for (float z1 = -halfBox; z1 <= halfBox; z1 += 0.05f) {
                        for (float y1 = 0.05f; y1 <= target.getBoundingBox().getLengthY(); y1 += 0.15f) {
                            Vec3d v1 = new Vec3d(target.getX() + x1, target.getY() + y1, target.getZ() + z1);
                            if (PlayerUtility.squaredDistanceFromEyes(v1) > attackRange.getPow2Value()) continue;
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
        if (PlayerUtility.squaredDistanceFromEyes(target.getPos().add(0.0, target.getEyeHeight(target.getPose()), 0.0)) > getSquaredRotateDistance() + 4.0f) {
            return false;
        }
        float halfBox = (float) (target.getBoundingBox().getLengthX() / 2.0);
        for (float x1 = -halfBox; x1 <= halfBox; x1 += 0.15f) {
            for (float z1 = -halfBox; z1 <= halfBox; z1 += 0.15f) {
                for (float y1 = 0.05f; y1 <= target.getBoundingBox().getLengthY(); y1 += 0.25f) {
                    Vec3d point = new Vec3d(target.getX() + x1, target.getY() + y1, target.getZ() + z1);
                    if (PlayerUtility.squaredDistanceFromEyes(point) > getSquaredRotateDistance()) continue;
                    float[] rotation = PlayerManager.calcAngle(point);
                    if (Managers.PLAYER.checkRtx(rotation[0], rotation[1], (float) Math.sqrt(getSquaredRotateDistance()), getWallRange(), rayTrace.getValue())) {
                        return true;
                    }
                }
            }
        }
        return false;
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
