package dev.reverie.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * Flat studio-style button. Built on the widget shape verified against the 26.2 client jar:
 * {@code AbstractButton#onPress(InputWithModifiers)} and the custom-render hook
 * {@code extractContents(GuiGraphicsExtractor, int, int, float)}.
 */
public class StyledButton extends AbstractButton {

    public enum Look { NORMAL, SELECTED, DANGER, MUTED }

    private final Runnable action;
    private Look look = Look.NORMAL;

    public StyledButton(int x, int y, int width, int height, String label, Runnable action) {
        super(x, y, width, height, Component.literal(label));
        this.action = action;
    }

    public StyledButton look(Look look) {
        this.look = look;
        return this;
    }

    public StyledButton enabled(boolean enabled) {
        this.active = enabled;
        return this;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        if (action != null && this.active) {
            action.run();
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float deltaTicks) {
        int bg = switch (look) {
            case SELECTED -> Theme.BUTTON_ON;
            case DANGER -> Theme.BUTTON_DANGER;
            default -> Theme.BUTTON;
        };
        int text = switch (look) {
            case SELECTED -> Theme.ACCENT;
            case DANGER -> Theme.TEXT;
            case MUTED -> Theme.MUTED;
            default -> Theme.TEXT;
        };
        if (!this.active) {
            text = Theme.MUTED;
        } else if (this.isHovered()) {
            bg = Theme.lighten(bg, 14);
        }
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        g.fill(x, y, x + w, y + h, bg);
        Theme.outline(g, x, y, w, h, look == Look.SELECTED ? Theme.ACCENT_DIM : Theme.BORDER);
        if (look == Look.SELECTED) {
            g.fill(x, y, x + 2, y + h, Theme.ACCENT);
        }
        g.centeredText(Minecraft.getInstance().font, getMessage(), x + w / 2, y + (h - 8) / 2, text);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
