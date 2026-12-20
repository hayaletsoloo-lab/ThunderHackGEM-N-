package thunder.hack.gui.clickui;

import com.google.common.collect.Lists;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import thunder.hack.core.Managers;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.features.hud.HudElement;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.client.ClickGui;
import thunder.hack.features.modules.client.HudEditor;
import thunder.hack.gui.font.FontRenderers;
import thunder.hack.utility.render.Render2DEngine;
import thunder.hack.utility.render.animation.AnimationUtility;
import thunder.hack.utility.render.animation.EaseOutBack;

import java.awt.Color;
import java.util.List;
import java.util.Objects;

import static thunder.hack.features.modules.Module.mc;
import static thunder.hack.features.modules.client.ClientSettings.isRu;

public class ClickGUI extends Screen {
    public static List<AbstractCategory> windows;
    public static boolean anyHovered;

    private boolean firstOpen;
    private float scrollY, closeAnimation, prevYaw, prevPitch, closeDirectionX, closeDirectionY;
    public static boolean close = false, imageDirection;

    public static String currentDescription = "";
    public EaseOutBack imageAnimation = new EaseOutBack(6);

    public ClickGUI() {
        super(Text.of("NewClickGUI"));
        windows = Lists.newArrayList();
        firstOpen = true;
        this.setInstance();
    }

    private static ClickGUI INSTANCE = new ClickGUI();

    public static ClickGUI getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new ClickGUI();
        }

        imageDirection = true;

        return INSTANCE;
    }

    public static ClickGUI getClickGui() {
        windows.forEach(AbstractCategory::init);
        return ClickGUI.getInstance();
    }

    private void setInstance() {
        INSTANCE = this;
    }

    public static float getResponsiveGap(int scaledWidth) {
        return Math.max(4f, Math.min(14f, scaledWidth * 0.008f));
    }

    public static float getResponsiveColumnWidth(int scaledWidth, int categoryCount) {
        if (categoryCount <= 0) return 110f;
        float gap = getResponsiveGap(scaledWidth);
        float usableWidth = scaledWidth * 0.92f - (categoryCount - 1) * gap;
        float rawColWidth = usableWidth / categoryCount;
        return Math.max(68f, Math.min(220f, rawColWidth));
    }

    public static int getResponsiveHeaderHeight(int scaledHeight) {
        return Math.max(16, Math.min(26, (int) (scaledHeight * 0.045f)));
    }

    public static float getResponsiveTopY(int scaledHeight) {
        return Math.max(12f, Math.min(36f, scaledHeight * 0.06f));
    }

    private void layoutWindows(boolean forceReposition) {
        int scaledWidth = mc.getWindow().getScaledWidth();
        int scaledHeight = mc.getWindow().getScaledHeight();

        int totalCats = 0;
        for (Module.Category c : Managers.MODULE.getCategories()) {
            if (c != Module.Category.HUD) totalCats++;
        }

        float gap = getResponsiveGap(scaledWidth);
        float colWidth = getResponsiveColumnWidth(scaledWidth, totalCats);
        int windowHeight = getResponsiveHeaderHeight(scaledHeight);
        float startY = getResponsiveTopY(scaledHeight);

        if (firstOpen) {
            float totalSpan = totalCats * colWidth + Math.max(0, totalCats - 1) * gap;
            float startX = (scaledWidth - totalSpan) / 2f;
            float offset = 0f;

            for (final Module.Category category : Managers.MODULE.getCategories()) {
                if (category == Module.Category.HUD) continue;
                Category window = new Category(
                        category,
                        Managers.MODULE.getModulesByCategory(category),
                        startX + offset,
                        startY,
                        colWidth,
                        windowHeight
                );
                window.setOpen(true);
                windows.add(window);
                offset += colWidth + gap;
            }
            firstOpen = false;
        } else if (!windows.isEmpty()) {
            int count = windows.size();
            float totalSpan = count * colWidth + Math.max(0, count - 1) * gap;
            float startX = (scaledWidth - totalSpan) / 2f;

            boolean outOfBounds = windows.getFirst().getX() < 0
                    || windows.getFirst().getY() < 0
                    || (windows.getLast().getX() + colWidth) > scaledWidth + 2f;

            if (forceReposition || outOfBounds) {
                float offset = 0f;
                for (AbstractCategory w : windows) {
                    w.setX(startX + offset);
                    w.setY(startY);
                    w.setWidth(colWidth);
                    w.setHeight(windowHeight);
                    offset += colWidth + gap;
                }
            } else {
                for (AbstractCategory w : windows) {
                    w.setWidth(colWidth);
                    w.setHeight(windowHeight);
                }
            }
        }
    }

    @Override
    protected void init() {
        layoutWindows(false);
        windows.forEach(AbstractCategory::init);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void tick() {
        windows.forEach(AbstractCategory::tick);
        imageAnimation.update(imageDirection);

        if (close) {
            if (mc.player != null) {
                if (mc.player.getPitch() > prevPitch)
                    closeDirectionY = (prevPitch - mc.player.getPitch()) * 300;

                if (mc.player.getPitch() < prevPitch)
                    closeDirectionY = (prevPitch - mc.player.getPitch()) * 300;

                if (mc.player.getYaw() > prevYaw)
                    closeDirectionX = (prevYaw - mc.player.getYaw()) * 300;

                if (mc.player.getYaw() < prevYaw)
                    closeDirectionX = (prevYaw - mc.player.getYaw()) * 300;
            }

            if (closeDirectionX < 1 && closeDirectionY < 1 && closeAnimation > 2)
                closeDirectionY = -3000;

            closeAnimation++;
            if (closeAnimation > 6) {
                close = false;
                windows.forEach(AbstractCategory::restorePos);
                close();
            }
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        if (ModuleManager.clickGui.blur.getValue())
            applyBlur(delta);

        anyHovered = false;

        int scaledWidth = mc.getWindow().getScaledWidth();
        int scaledHeight = mc.getWindow().getScaledHeight();

        ClickGui.Image image = ModuleManager.clickGui.image.getValue();

        if (image != ClickGui.Image.None) {
            RenderSystem.setShaderTexture(0, image.file);

            Render2DEngine.renderTexture(context.getMatrices(),
                    scaledWidth - image.fileWidth * imageAnimation.getAnimationd(),
                    scaledHeight - image.fileHeight,
                    image.fileWidth,
                    image.fileHeight,
                    0, 0,
                    image.fileWidth, image.fileHeight, image.fileWidth, image.fileHeight);
        }

        if (closeAnimation <= 6) {
            windows.forEach(w -> {
                w.setX((float) (w.getX() + closeDirectionX * AnimationUtility.deltaTime()));
                w.setY((float) (w.getY() + closeDirectionY * AnimationUtility.deltaTime()));
            });
        }

        if (Module.fullNullCheck()) {
            Render2DEngine.drawRect(context.getMatrices(), 0, 0, scaledWidth, scaledHeight, new Color(12, 10, 18, 120));
        }

        if (ModuleManager.clickGui.scrollMode.getValue() == ClickGui.scrollModeEn.Old) {
            for (AbstractCategory window : windows) {
                if (InputUtil.isKeyPressed(mc.getWindow().getHandle(), 264))
                    window.setY(window.getY() + 2);
                if (InputUtil.isKeyPressed(mc.getWindow().getHandle(), 265))
                    window.setY(window.getY() - 2);
                if (InputUtil.isKeyPressed(mc.getWindow().getHandle(), 262))
                    window.setX(window.getX() + 2);
                if (InputUtil.isKeyPressed(mc.getWindow().getHandle(), 263))
                    window.setX(window.getX() - 2);
                if (scrollY != 0)
                    window.setY(window.getY() + scrollY);
            }
        } else {
            for (AbstractCategory window : windows)
                if (scrollY != 0)
                    window.setModuleOffset(scrollY, mouseX, mouseY);
        }

        scrollY = 0;
        windows.forEach(w -> w.render(context, mouseX, mouseY, delta));

        if (!Objects.equals(currentDescription, "") && ModuleManager.clickGui.descriptions.getValue()) {
            float boxWidth = FontRenderers.sf_medium.getStringWidth(currentDescription) + 8;
            float descX = Math.max(6f, Math.min(mouseX + 7f, scaledWidth - boxWidth - 6f));
            float descY = Math.max(6f, Math.min(mouseY + 5f, scaledHeight - 24f));

            Render2DEngine.drawRect(context.getMatrices(), descX, descY, boxWidth, 13, new Color(20, 17, 28, 235));
            Render2DEngine.drawRect(context.getMatrices(), descX, descY + 12, boxWidth, 1, Render2DEngine.applyOpacity(HudEditor.getColor(0), 0.75f));
            FontRenderers.sf_medium.drawString(context.getMatrices(), currentDescription, descX + 4f, descY + 3f, new Color(235, 232, 245).getRGB());
            currentDescription = "";
        }

        if (ModuleManager.clickGui.tips.getValue() && !close) {
            String compactTip = isRu()
                    ? "ЛКМ — вкл/выкл | ПКМ — настройки | Колёсико — прокрутка"
                    : "LMB — Toggle | RMB — Settings | Scroll — Move";
            FontRenderers.sf_medium.drawString(
                    context.getMatrices(),
                    compactTip,
                    8,
                    scaledHeight - 14,
                    new Color(210, 206, 222, 205).getRGB()
            );
        }

        if (!HudElement.anyHovered && !ClickGUI.anyHovered)
            if (GLFW.glfwGetPlatform() != GLFW.GLFW_PLATFORM_WAYLAND) {
                GLFW.glfwSetCursor(mc.getWindow().getHandle(), GLFW.glfwCreateStandardCursor(GLFW.GLFW_ARROW_CURSOR));
            }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scrollY += (int) (verticalAmount * 8D);
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        windows.forEach(w -> {
            w.mouseClicked((int) mouseX, (int) mouseY, button);
            windows.forEach(w1 -> {
                if (w.dragging && w != w1) w1.dragging = false;
            });
        });
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        windows.forEach(w -> w.mouseReleased((int) mouseX, (int) mouseY, button));
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean charTyped(char key, int modifier) {
        windows.forEach(w -> w.charTyped(key, modifier));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        windows.forEach(w -> w.keyTyped(keyCode));

        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (mc.player == null || !ModuleManager.clickGui.closeAnimation.getValue()) {
                imageDirection = false;
                imageAnimation.reset();
                super.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }

            if (close)
                return true;

            imageDirection = false;

            windows.forEach(AbstractCategory::savePos);

            closeDirectionX = 0;
            closeDirectionY = 0;

            close = true;
            mc.mouse.lockCursor();

            closeAnimation = 0;
            if (mc.player != null) {
                prevYaw = mc.player.getYaw();
                prevPitch = mc.player.getPitch();
            }
            return true;
        }

        return false;
    }
}
