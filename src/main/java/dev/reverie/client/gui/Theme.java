package dev.reverie.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Colours (ARGB) and tiny drawing helpers for the REVERIE studio look: dark glass panels, warm amber accent. */
public final class Theme {

    public static final int DIM = 0xA0070810;
    public static final int PANEL = 0xEE121420;
    public static final int SIDEBAR = 0xF20C0E17;
    public static final int HEADER = 0xF2090B13;
    public static final int FIELD = 0xFF181B28;
    public static final int BORDER = 0xFF2A2E40;
    public static final int ACCENT = 0xFFE3B35F;
    public static final int ACCENT_DIM = 0xFF6B5630;
    public static final int TEXT = 0xFFE8EAF2;
    public static final int MUTED = 0xFF8A90A6;
    public static final int GOOD = 0xFF7CD39A;
    public static final int WARN = 0xFFE8A55F;
    public static final int BAD = 0xFFE5636E;

    public static final int BUTTON = 0xFF1B1E2C;
    public static final int BUTTON_ON = 0xFF3A2F18;
    public static final int BUTTON_DANGER = 0xFF4A1F27;

    private Theme() {
    }

    public static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    public static int lighten(int argb, int amount) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >> 16) & 0xFF) + amount);
        int gr = Math.min(255, ((argb >> 8) & 0xFF) + amount);
        int b = Math.min(255, (argb & 0xFF) + amount);
        return (a << 24) | (r << 16) | (gr << 8) | b;
    }

    /** Multiplies the alpha channel by {@code factor} (0..1). */
    public static int fade(int argb, float factor) {
        int a = (int) (((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, factor)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }
}
