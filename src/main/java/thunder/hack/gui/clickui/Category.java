package thunder.hack.gui.clickui;

import net.minecraft.client.gui.DrawContext;
import thunder.hack.ThunderHack;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.client.BaritoneSettings;
import thunder.hack.gui.font.FontRenderers;
import thunder.hack.utility.render.Render2DEngine;
import thunder.hack.utility.render.animation.AnimationUtility;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

import static thunder.hack.features.modules.Module.mc;

public class Category extends AbstractCategory {
    private boolean scrollHover;
    private final List<AbstractButton> buttons;

    public float catHeight;

    public Category(Module.Category category, ArrayList<Module> features, float x, float y, float width, float height) {
        super(category.getName(), x, y, width, height);
        buttons = new ArrayList<>();

        features.forEach(feature -> {
            if (!(feature instanceof BaritoneSettings) || ThunderHack.baritone)
                buttons.add(new ModuleButton(feature));
        });
    }

    @Override
    public void init() {
        buttons.forEach(AbstractButton::init);
    }

    private float getResponsiveRowHeight() {
        int scaledHeight = mc.getWindow().getScaledHeight();
        int scaledWidth = mc.getWindow().getScaledWidth();
        float availableForSeven = (scaledHeight - getY() - height - 28f) / 7.5f;
        float baseRow = Math.max(14f, ModuleManager.clickGui.moduleHeight.getValue() * 1.35f);
        float scaleFactor = Math.max(0.75f, Math.min(1.45f, scaledWidth / 1280f));
        return Math.max(13f, Math.min(baseRow * scaleFactor, Math.max(13f, availableForSeven)));
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        int scaledWidth = mc.getWindow().getScaledWidth();
        int scaledHeight = mc.getWindow().getScaledHeight();
        int totalCats = ClickGUI.windows != null && !ClickGUI.windows.isEmpty() ? ClickGUI.windows.size() : 6;

        setWidth(ClickGUI.getResponsiveColumnWidth(scaledWidth, totalCats));
        setHeight(ClickGUI.getResponsiveHeaderHeight(scaledHeight));

        float rowHeight = getResponsiveRowHeight();
        float rowStep = rowHeight + 2f;
        float sevenModulesHeight = (rowStep * 7f) + 6f;
        float screenLimitHeight = Math.max(90f, scaledHeight - getY() - height - 22f);

        float maxVisibleHeight = Math.min((float) getButtonsHeight(), Math.min(sevenModulesHeight, screenLimitHeight));
        catHeight = AnimationUtility.fast(catHeight, maxVisibleHeight, 30f);

        scrollHover = Render2DEngine.isHovered(mouseX, mouseY, getX(), getY() + height, width, catHeight);

        context.getMatrices().push();

        Color panelBg = new Color(20, 17, 28, 215);
        Color headerBg = new Color(26, 22, 36, 238);
        Color dividerColor = new Color(75, 65, 95, 130);

        float bodyTop = getY() + height;
        float sidePad = Math.max(4f, Math.min(8f, width * 0.05f));

        if (isOpen()) {
            Render2DEngine.drawRect(context.getMatrices(), getX(), bodyTop, width, catHeight, panelBg);
            Render2DEngine.addWindow(context.getMatrices(), getX(), bodyTop, getX() + width, bodyTop + catHeight, 1f);

            for (AbstractButton button : buttons) {
                button.setY(bodyTop + moduleOffset);
                button.setX(getX() + sidePad);
                button.setWidth(width - sidePad * 2f);
                button.setHeight((int) rowHeight);
                button.render(context, mouseX, mouseY, delta);
            }

            Render2DEngine.popWindow();
        }

        Render2DEngine.drawRect(context.getMatrices(), getX(), getY(), width, height, headerBg);
        Render2DEngine.drawRect(context.getMatrices(), getX() + sidePad, bodyTop - 1, width - sidePad * 2f, 1f, dividerColor);
        FontRenderers.categories.drawCenteredString(
                context.getMatrices(),
                getName(),
                getX() + width / 2f,
                getY() + height / 2f - 4.5f,
                new Color(242, 240, 248).getRGB()
        );

        context.getMatrices().pop();
        updatePosition();
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int button) {
        if (button == 1 && hovered) {
            setOpen(!isOpen());
        }
        super.mouseClicked(mouseX, mouseY, button);

        if (isOpen() && scrollHover)
            buttons.forEach(b -> b.mouseClicked(mouseX, mouseY, button));
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY, int button) {
        super.mouseReleased(mouseX, mouseY, button);
        if (isOpen())
            buttons.forEach(b -> b.mouseReleased(mouseX, mouseY, button));
    }

    @Override
    public boolean keyTyped(int keyCode) {
        if (isOpen()) {
            for (AbstractButton button : buttons) {
                button.keyTyped(keyCode);
            }
        }
        return false;
    }

    @Override
    public void charTyped(char key, int keyCode) {
        if (isOpen()) {
            for (AbstractButton button : buttons) {
                button.charTyped(key, keyCode);
            }
        }
    }

    @Override
    public void onClose() {
        super.onClose();
        buttons.forEach(AbstractButton::onGuiClosed);
    }

    @Override
    public void tick() {
        buttons.forEach(AbstractButton::tick);
    }

    private void updatePosition() {
        float rowHeight = getResponsiveRowHeight();
        float offsetY = 4f;
        for (AbstractButton button : buttons) {
            button.setTargetOffset(offsetY);
            button.setHeight((int) rowHeight);
            if (button instanceof ModuleButton mbutton) {
                if (mbutton.isOpen()) {
                    for (AbstractElement element : mbutton.getElements()) {
                        if (element.isVisible())
                            offsetY += element.getHeight();
                    }
                    offsetY += 2f;
                }
            }
            offsetY += rowHeight + 2f;
        }
    }

    @Override
    public void hudClicked(Module module) {
        for (AbstractButton button : buttons) {
            if (button instanceof ModuleButton mbutton && mbutton.module == module)
                mbutton.setOpen(true);
        }
    }

    public double getButtonsHeight() {
        float rowHeight = getResponsiveRowHeight();
        double height = 6;
        for (AbstractButton button : buttons) {
            if (button instanceof ModuleButton mbutton) {
                if (mbutton.isOpen())
                    height += 2f;
                height += mbutton.getElementsHeight();
            }
            height += rowHeight + 2f;
        }
        return height;
    }
}
