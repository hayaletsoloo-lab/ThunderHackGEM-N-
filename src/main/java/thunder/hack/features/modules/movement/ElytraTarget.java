package thunder.hack.features.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.network.PendingUpdateManager;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.HandSwingC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import thunder.hack.core.Managers;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.player.ElytraHelper;
import thunder.hack.injection.accesors.IClientWorldMixin;
import thunder.hack.setting.Setting;
import thunder.hack.setting.impl.ColorSetting;
import thunder.hack.utility.render.Render3DEngine;

import java.awt.Color;

public class ElytraTarget extends Module {
    public final Setting<Boolean> drawBox = new Setting<>("DrawBox", true);
    public final Setting<ColorSetting> boxColor = new Setting<>("BoxColor", new ColorSetting(new Color(0, 140, 255, 120).getRGB()));
    public final Setting<Float> distanceInFront = new Setting<>("DistanceInFront", 2.5f, 0.0f, 20.0f);
    public final Setting<Float> distance = new Setting<>("Distance", 100.0f, 10.0f, 400.0f);
    public final Setting<Boolean> autoFirework = new Setting<>("AutoFirework", true);
    public final Setting<Integer> fireworkDelay = new Setting<>("FireworkDelay", 1000, 200, 5000, v -> autoFirework.getValue());

    public static PlayerEntity target = null;
    public static Vec3d predictedPos = null;

    private World lastWorld;
    private long lastFireworkTime = 0L;

    public ElytraTarget() {
        super("ElytraTarget", Category.MOVEMENT);
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null) {
            target = null;
            predictedPos = null;
            return;
        }
        if (mc.world != lastWorld) {
            target = null;
            lastWorld = mc.world;
        }

        target = findTarget();
        if (target != null) {
            predictedPos = getFrontPosition(target, distanceInFront.getValue());
            useFireworkIfNeeded();
        } else {
            predictedPos = null;
        }
    }

    private PlayerEntity findTarget() {
        PlayerEntity bestTarget = null;
        float closestDistance = distance.getValue();

        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player
                    || !player.isAlive()
                    || player.isRemoved()
                    || player.getHealth() <= 0.0f
                    || Managers.FRIEND.isFriend(player)) {
                continue;
            }

            boolean isFlying = player.isFallFlying()
                    || (player.getInventory().getArmorStack(2).isOf(Items.ELYTRA) && !player.isOnGround());
            if (!isFlying) {
                continue;
            }

            float d = mc.player.distanceTo(player);
            if (d < closestDistance) {
                bestTarget = player;
                closestDistance = d;
            }
        }
        return bestTarget;
    }

    @Override
    public void onRender3D(MatrixStack stack) {
        if (target != null && predictedPos != null && drawBox.getValue()) {
            Box targetBox = target.getBoundingBox();
            double w = (targetBox.maxX - targetBox.minX) / 2.0;
            double h = targetBox.maxY - targetBox.minY;
            Box box = new Box(
                    predictedPos.x - w,
                    predictedPos.y,
                    predictedPos.z - w,
                    predictedPos.x + w,
                    predictedPos.y + h,
                    predictedPos.z + w
            );
            Color color = boxColor.getValue().getColorObject();
            Render3DEngine.drawFilledBox(stack, box, color);
            Render3DEngine.drawBoxOutline(box, color, 2.0f);
        }
    }

    private Vec3d getFrontPosition(Entity entity, double frontDist) {
        Vec3d entityPos = entity.getPos();
        Vec3d lookVec = entity.getRotationVector();
        Vec3d horizontalLook = new Vec3d(lookVec.x, 0.0, lookVec.z);
        if (horizontalLook.lengthSquared() > 1.0E-6) {
            horizontalLook = horizontalLook.normalize();
        }
        Vec3d frontPos = entityPos.add(horizontalLook.multiply(frontDist));
        return new Vec3d(frontPos.x, entityPos.y + 1.2, frontPos.z);
    }

    private void useFireworkIfNeeded() {
        if (mc.player == null || mc.world == null || mc.getNetworkHandler() == null || !autoFirework.getValue()) {
            return;
        }
        if (!mc.player.isFallFlying()) {
            return;
        }
        if (System.currentTimeMillis() - lastFireworkTime < fireworkDelay.getValue()) {
            return;
        }

        int fireworkSlot = -1;
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getStack(i).getItem() == Items.FIREWORK_ROCKET) {
                fireworkSlot = i;
                break;
            }
        }
        if (fireworkSlot == -1) {
            return;
        }

        ElytraHelper helper = ElytraHelper.getInstance();
        String mode = helper.getFireWorkMode();
        boolean shouldSwing = helper.isSwingEnabled();
        int oldSlot = mc.player.getInventory().selectedSlot;

        if ("Legit".equalsIgnoreCase(mode)) {
            mc.player.getInventory().selectedSlot = fireworkSlot;
            if (mc.interactionManager != null) {
                mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
            }
            if (shouldSwing) {
                mc.player.swingHand(Hand.MAIN_HAND);
            }
        } else {
            if (oldSlot != fireworkSlot) {
                mc.player.getInventory().selectedSlot = fireworkSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(fireworkSlot));
            }
            try (PendingUpdateManager pendingUpdateManager = ((IClientWorldMixin) mc.world).getPendingUpdateManager().incrementSequence()) {
                int sequence = pendingUpdateManager.getSequence();
                mc.getNetworkHandler().sendPacket(new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, sequence, mc.player.getYaw(), mc.player.getPitch()));
            }
            if (shouldSwing) {
                mc.getNetworkHandler().sendPacket(new HandSwingC2SPacket(Hand.MAIN_HAND));
            }
            if (oldSlot != fireworkSlot) {
                mc.player.getInventory().selectedSlot = oldSlot;
                mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(oldSlot));
            }
        }

        lastFireworkTime = System.currentTimeMillis();
    }

    @Override
    public void onDisable() {
        target = null;
        predictedPos = null;
    }
}
