package thunder.hack.gui.clickui;

import net.minecraft.client.gui.DrawContext;
import thunder.hack.ThunderHack;
import thunder.hack.core.manager.client.ModuleManager;
import thunder.hack.features.modules.Module;
import thunder.hack.features.modules.client.BaritoneSettings;
import thunder.hack.features.modules.client.HudEditor;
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

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);

        setWidth(Math.max(108f, ModuleManager.clickGui.moduleWidth.getValue()));

        float maxVisibleHeight = Math.min(
                (float) getButtonsHeight(),
                Math.max(140f, mc.getWindow().getScaledHeight() - getY() - height - 24f)
        );
        catHeight = AnimationUtility.fast(catHeight, maxVisibleHeight, 30f);

        scrollHover = Render2DEngine.isHovered(mouseX, mouseY, getX(), getY() + height, width, catHeight);

        context.getMatrices().push();

        Color panelBg = new Color(18, 16, 24, 210);
        Color headerBg = new Color(24, 21, 32, 235);
        Color dividerColor = new Color(65, 58, 82, 140);

        float bodyTop = getY() + height;

        if (isOpen()) {
            Render2DEngine.drawRect(context.getMatrices(), getX(), bodyTop, width, catHeight, panelBg);
            Render2DEngine.addWindow(context.getMatrices(), getX(), bodyTop, getX() + width, bodyTop + catHeight, 1f);

            for (AbstractButton button : buttons) {
                button.setY(bodyTop + moduleOffset);
                button.setX(getX() + 4);
                button.setWidth(width - 8);
                button.setHeight(Math.max(14, ModuleManager.clickGui.moduleHeight.getValue()));
                button.render(context, mouseX, mouseY, delta);
            }

            Render2DEngine.popWindow();
        }

        Render2DEngine.drawRect(context.getMatrices(), getX(), getY(), width, height, headerBg);
        Render2DEngine.drawRect(context.getMatrices(), getX() + 6, bodyTop - 1, width - 12, 1f, dividerColor);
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
        float offsetY = 2f;
        for (AbstractButton button : buttons) {
            button.setTargetOffset(offsetY);
            if (button instanceof ModuleButton mbutton) {
                if (mbutton.isOpen()) {
                    for (AbstractElement element : mbutton.getElements()) {
                        if (element.isVisible())
                            offsetY += element.getHeight();
                    }
                    offsetY += 2f;
                }
            }
            offsetY += button.getHeight() + 1f;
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
        double height = 4;
        for (AbstractButton button : buttons) {
            if (button instanceof ModuleButton mbutton) {
                if (mbutton.isOpen())
                    height += 2f;
                height += mbutton.getElementsHeight();
            }
            height += button.getHeight() + 1f;
        }
        return height;
    }
}
