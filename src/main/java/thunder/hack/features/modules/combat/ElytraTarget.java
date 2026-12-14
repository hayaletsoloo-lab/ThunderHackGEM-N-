package thunder.hack.features.modules.movement;

import meteordevelopment.orbit.EventHandler;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import thunder.hack.events.impl.PlayerUpdateEvent;
import thunder.hack.features.modules.Module;
import thunder.hack.setting.Setting;

import java.util.Comparator;

public class ElytraTarget extends Module {
    public final Setting<Float> range = new Setting<>("Range", 40.0f, 5.0f, 120.0f);
    public final Setting<Float> minFireworkDistance = new Setting<>("MinFireworkDist", 4.5f, 1.0f, 15.0f);
    public final Setting<Float> predictTicks = new Setting<>("PredictTicks", 4.0f, 0.0f, 15.0f);
    public final Setting<Boolean> autoFirework = new Setting<>("AutoFirework", true);
    public final Setting<Integer> fireworkDelay = new Setting<>("FireworkDelay", 14, 4, 40, v -> autoFirework.getValue());
    public final Setting<Boolean> onlyFlyingTarget = new Setting<>("OnlyFlyingTarget", true);

    public static PlayerEntity target;
    public static Vec3d predictedPos = Vec3d.ZERO;

    private int fireworkCooldown = 0;
    private int savedFireworkSlot = -1;

    public ElytraTarget() {
        super("ElytraTarget", Category.MOVEMENT);
    }

    @EventHandler
    public void onUpdate(PlayerUpdateEvent event) {
        if (mc.player == null || mc.world == null) {
            resetState();
            return;
        }

        if (fireworkCooldown > 0) {
            fireworkCooldown--;
        }

        if (!mc.player.isFallFlying()) {
            target = null;
            predictedPos = mc.player.getPos();
            return;
        }

        target = mc.world.getPlayers().stream()
                .filter(p -> p != mc.player && p.isAlive() && !p.isSpectator())
                .filter(p -> !onlyFlyingTarget.getValue() || p.isFallFlying())
                .filter(p -> mc.player.distanceTo(p) <= range.getValue())
                .min(Comparator.comparingDouble(p -> mc.player.squaredDistanceTo(p)))
                .orElse(null);

        if (target == null) {
            predictedPos = mc.player.getPos();
            return;
        }

        predictedPos = calcPredictedPos(target, predictTicks.getValue());

        if (autoFirework.getValue()) {
            double distToTarget = mc.player.distanceTo(target);
            if (distToTarget > minFireworkDistance.getValue() && fireworkCooldown <= 0) {
                int fwSlot = ensureFireworkInHotbar();
                if (fwSlot != -1) {
                    useFirework(fwSlot);
                    fireworkCooldown = fireworkDelay.getValue();
                }
            }
        }
    }

    private Vec3d calcPredictedPos(PlayerEntity ent, float ticks) {
        double vx = ent.getX() - ent.prevX;
        double vy = ent.getY() - ent.prevY;
        double vz = ent.getZ() - ent.prevZ;
        return new Vec3d(
                ent.getX() + vx * ticks,
                ent.getY() + vy * ticks + ent.getEyeHeight(ent.getPose()) * 0.5,
                ent.getZ() + vz * ticks
        );
    }

    private int ensureFireworkInHotbar() {
        for (int i = 0; i < 9; i++) {
            if (isFirework(mc.player.getInventory().getStack(i))) {
                savedFireworkSlot = i;
                return i;
            }
        }

        if (mc.interactionManager == null) return -1;
        int destSlot = (savedFireworkSlot >= 0 && savedFireworkSlot <= 8) ? savedFireworkSlot : 8;
        for (int i = 9; i < 36; i++) {
            if (isFirework(mc.player.getInventory().getStack(i))) {
                mc.interactionManager.clickSlot(
                        mc.player.playerScreenHandler.syncId,
                        i,
                        destSlot,
                        SlotActionType.SWAP,
                        mc.player
                );
                savedFireworkSlot = destSlot;
                return destSlot;
            }
        }
        return -1;
    }

    private void useFirework(int slot) {
        if (mc.getNetworkHandler() == null || mc.interactionManager == null) return;
        int prevSlot = mc.player.getInventory().selectedSlot;

        if (prevSlot != slot) {
            mc.player.getInventory().selectedSlot = slot;
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }

        mc.getNetworkHandler().sendPacket(new PlayerInteractItemC2SPacket(
                Hand.MAIN_HAND,
                0,
                mc.player.getYaw(),
                mc.player.getPitch()
        ));
        mc.player.swingHand(Hand.MAIN_HAND);

        if (prevSlot != slot && prevSlot >= 0 && prevSlot <= 8) {
            mc.player.getInventory().selectedSlot = prevSlot;
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(prevSlot));
        }
    }

    private boolean isFirework(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() == Items.FIREWORK_ROCKET;
    }

    private void resetState() {
        target = null;
        predictedPos = Vec3d.ZERO;
        fireworkCooldown = 0;
    }

    @Override
    public void onDisable() {
        resetState();
    }

    public static Entity getTargetEntity() {
        return target;
    }
}
