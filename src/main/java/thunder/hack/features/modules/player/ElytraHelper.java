package thunder.hack.features.modules.player;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.CloseHandledScreenC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Hand;
import thunder.hack.core.Managers;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.client.ClientSettings;
import thunder.hack.setting.Setting;
import thunder.hack.setting.impl.Bind;
import thunder.hack.utility.Timer;
import thunder.hack.utility.player.InteractionUtility;
import thunder.hack.utility.player.InventoryUtility;
import thunder.hack.utility.player.SearchInvResult;

public class ElytraHelper extends Module {
    private static ElytraHelper INSTANCE = new ElytraHelper();

    private final Setting<Bind> switchButton = new Setting<>("SwitchButton", new Bind(-1, false, false));
    private final Setting<Bind> fireWorkButton = new Setting<>("FireWorkButton", new Bind(-1, false, false));
    private final Setting<FireWorkMode> fireWorkMode = new Setting<>("FireWorkMode", FireWorkMode.Normal);
    private final Setting<Boolean> autoFirework = new Setting<>("AutoFirework", false);
    private final Setting<Bind> legitFireworkKey = new Setting<>("LegitKey", new Bind(-1, false, false), v -> fireWorkMode.getValue() == FireWorkMode.Legit);
    private final Setting<Boolean> slotReturn = new Setting<>("SlotReturn", true, v -> fireWorkMode.getValue() == FireWorkMode.Normal);
    private final Setting<Integer> delay = new Setting<>("Delay", 100, 1, 1000, v -> (fireWorkMode.getValue() == FireWorkMode.Normal && slotReturn.getValue()) || autoFirework.getValue());
    private final Setting<Boolean> swing = new Setting<>("Swing", true);

    private final Timer fireworkTimer = new Timer();
    private final Timer returnTimer = new Timer();
    private int returnSlot = -1;
    private int returnInvSlot = -1;
    public static boolean swapping = false;

    public ElytraHelper() {
        super("ElytraHelper", Category.PLAYER);
        INSTANCE = this;
    }

    public static ElytraHelper getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new ElytraHelper();
        }
        return INSTANCE;
    }

    @Override
    public void onUpdate() {
        if (mc.player == null || mc.world == null) {
            return;
        }
        if (mc.currentScreen == null) {
            if (switchButton.getValue().getKey() != -1 && isKeyPressed(switchButton.getValue().getKey())) {
                swapChest(false);
            }
            if (fireWorkButton.getValue().getKey() != -1 && isKeyPressed(fireWorkButton.getValue().getKey()) && mc.player.isFallFlying()) {
                useFireWork();
            }
            if (legitFireworkKey.getValue().getKey() != -1 && isKeyPressed(legitFireworkKey.getValue().getKey()) && mc.player.isFallFlying()) {
                useFireWork();
            }
        }
        if (autoFirework.getValue() && mc.player.isFallFlying() && mc.currentScreen == null) {
            float tps = Managers.SERVER.getTPS();
            float tpsFactor = 20.0f / (tps <= 0.0f ? 20.0f : tps);
            long syncedDelay = (long) (delay.getValue() * tpsFactor);
            if (fireworkTimer.passedMs(syncedDelay)) {
                useFireWork();
                fireworkTimer.reset();
            }
        }
        if (returnSlot != -1 && returnTimer.passedMs(delay.getValue())) {
            if (returnInvSlot != -1 && mc.interactionManager != null) {
                mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, returnInvSlot, mc.player.getInventory().selectedSlot, SlotActionType.SWAP, mc.player);
                sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
                returnInvSlot = -1;
            }
            returnSlot = -1;
        }
    }

    public void useFireWork() {
        if (mc.player == null || mc.interactionManager == null) return;
        SearchInvResult fireWorkResult = InventoryUtility.findItemInInventory(Items.FIREWORK_ROCKET);
        if (!fireWorkResult.found()) {
            sendMessage(ClientSettings.isRu() ? "У тебя нет фейерверков!" : "You've got no fireworks!");
            return;
        }
        if (fireWorkMode.getValue() == FireWorkMode.Legit) {
            int previousSlot = mc.player.getInventory().selectedSlot;
            int fireworkSlot = fireWorkResult.slot();
            swapping = true;

            try {
                if (fireworkSlot == previousSlot + 36) {
                    mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
                    if (swing.getValue()) {
                        mc.player.swingHand(Hand.MAIN_HAND);
                    }
                } else {
                    mc.interactionManager.clickSlot(
                            mc.player.currentScreenHandler.syncId,
                            fireworkSlot,
                            previousSlot,
                            SlotActionType.SWAP,
                            mc.player
                    );
                    sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
                    InteractionUtility.sendSequencedPacket(id ->
                            new PlayerInteractItemC2SPacket(Hand.MAIN_HAND, id, mc.player.getYaw(), mc.player.getPitch())
                    );
                    if (swing.getValue()) {
                        mc.player.swingHand(Hand.MAIN_HAND);
                    }
                    mc.interactionManager.clickSlot(
                            mc.player.currentScreenHandler.syncId,
                            fireworkSlot,
                            previousSlot,
                            SlotActionType.SWAP,
                            mc.player
                    );
                    sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
                }

                if (mc.player.getInventory().selectedSlot != previousSlot) {
                    mc.player.getInventory().selectedSlot = previousSlot;
                    if (mc.getNetworkHandler() != null) {
                        mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(previousSlot));
                    }
                }
            } finally {
                swapping = false;
            }
            return;
        }

        SearchInvResult hotbarFireWorkResult = InventoryUtility.findItemInHotBar(Items.FIREWORK_ROCKET);
        if (fireWorkMode.getValue() == FireWorkMode.Normal && slotReturn.getValue()) {
            returnSlot = mc.player.getInventory().selectedSlot;
            returnInvSlot = hotbarFireWorkResult.found() ? -1 : (fireWorkResult.found() ? fireWorkResult.slot() : -1);
            returnTimer.reset();
        }
        InventoryUtility.saveSlot();
        if (hotbarFireWorkResult.found()) {
            hotbarFireWorkResult.switchTo();
        } else {
            mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, fireWorkResult.slot(), mc.player.getInventory().selectedSlot, SlotActionType.SWAP, mc.player);
            sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
        }
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        if (swing.getValue()) {
            mc.player.swingHand(Hand.MAIN_HAND);
        }
        if (fireWorkMode.getValue() == FireWorkMode.Silent) {
            InventoryUtility.returnSlot();
            if (!hotbarFireWorkResult.found()) {
                mc.interactionManager.clickSlot(mc.player.currentScreenHandler.syncId, fireWorkResult.slot(), mc.player.getInventory().selectedSlot, SlotActionType.SWAP, mc.player);
                sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
            }
        }
    }

    public static int getChestPlateSlot() {
        Item[] items = {
                Items.NETHERITE_CHESTPLATE,
                Items.DIAMOND_CHESTPLATE,
                Items.CHAINMAIL_CHESTPLATE,
                Items.IRON_CHESTPLATE,
                Items.GOLDEN_CHESTPLATE,
                Items.LEATHER_CHESTPLATE
        };
        for (Item item : items) {
            SearchInvResult slot = InventoryUtility.findItemInInventory(item);
            if (slot.found()) {
                return slot.slot();
            }
        }
        return -1;
    }

    private void swapChest(boolean disable) {
        if (mc.player == null || mc.interactionManager == null) return;
        SearchInvResult result = InventoryUtility.findItemInInventory(Items.ELYTRA);
        if (mc.player.getInventory().getStack(38).getItem() == Items.ELYTRA) {
            int slot = getChestPlateSlot();
            if (slot == -1) {
                String msg = ClientSettings.isRu() ? "У тебя нет нагрудника!" : "You don't have a chestplate!";
                if (disable) {
                    disable(msg);
                } else {
                    sendMessage(msg);
                }
                return;
            }
            clickSlot(slot);
            clickSlot(6);
            clickSlot(slot);
            sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
        } else {
            if (!result.found()) {
                String msg = ClientSettings.isRu() ? "У тебя нет элитры!" : "You don't have an elytra!";
                if (disable) {
                    disable(msg);
                } else {
                    sendMessage(msg);
                }
                return;
            }
            clickSlot(result.slot());
            clickSlot(6);
            clickSlot(result.slot());
            sendPacket(new CloseHandledScreenC2SPacket(mc.player.currentScreenHandler.syncId));
        }
        if (disable) {
            disable(ClientSettings.isRu() ? "Свапнул! Отключаю.." : "Swapped! Disabling..");
        }
    }

    public String getFireWorkMode() {
        return fireWorkMode.getValue().name();
    }

    public boolean isSwingEnabled() {
        return swing.getValue();
    }

    public enum FireWorkMode {
        Silent,
        Normal,
        Legit
    }
}
