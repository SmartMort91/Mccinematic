package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.core.project.Project;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The REVERIE studio window: a sidebar of sections and a content area owned by a {@link Page}. Pages are
 * rebuilt (widgets recreated) whenever their state changes; the screen itself never overrides input events,
 * relying only on widgets whose 26.2 shape is verified (buttons, slider, edit box).
 */
public final class ReverieScreen extends Screen {

    private static final int SIDEBAR_W = 124;
    private static final int HEADER_H = 26;
    private static final int PAD = 10;
    private static final int ROW = 18;

    private static Section lastSection = Section.PROJECTS;

    private record Label(String text, int x, int y, int color) {
    }

    private record Rect(int x, int y, int w, int h, int color) {
    }

    private record Hint(EditBox box, String text) {
    }

    private final List<Label> labels = new ArrayList<>();
    private final List<Label> overlays = new ArrayList<>();
    private final List<Rect> rects = new ArrayList<>();
    private final List<Hint> hints = new ArrayList<>();
    private final long openedAt = System.currentTimeMillis();

    private Section section = lastSection;
    private Page page;
    private boolean rebuildPending;
    private int seenListVersion = -1;
    private Object seenKey;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;

    public ReverieScreen() {
        super(Component.literal("REVERIE"));
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void init() {
        panelW = Math.min(width - 20, 800);
        panelH = Math.min(height - 20, 470);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
        if (page == null) {
            page = createPage(section);
        }
        ReverieRuntime.get().refreshProjectList();
        rebuildAll();
    }

    @Override
    public boolean isPauseScreen() {
        return false; // the world keeps running so previews and time/weather changes are live
    }

    private Page createPage(Section s) {
        return switch (s) {
            case GENERATE -> new GeneratePage(this);
            case PROJECTS -> new ProjectsPage(this);
            case CAMERA -> new CameraPage(this);
            case PLAYERS -> new PlayersPage(this);
            case WORLD -> new WorldPage(this);
            case LOCATIONS -> new LocationsPage(this);
            case SETTINGS -> new SettingsPage(this);
            default -> new PlannedPage(this, s);
        };
    }

    // ------------------------------------------------------------------ building

    private void rebuildAll() {
        clearWidgets();
        labels.clear();
        overlays.clear();
        rects.clear();
        hints.clear();
        buildSidebar();

        int cx = panelX + SIDEBAR_W + PAD;
        int cy = panelY + HEADER_H + PAD;
        int cw = panelW - SIDEBAR_W - PAD * 2;
        int ch = panelH - HEADER_H - PAD * 2;
        label(section.label.toUpperCase(), cx, cy, Theme.ACCENT);
        rect(cx, cy + 11, cw, 1, Theme.BORDER);
        page.build(cx, cy + 20, cw, ch - 20);
    }

    private void buildSidebar() {
        Section[] all = Section.values();
        int avail = panelH - HEADER_H - 16;
        int step = Math.min(22, avail / all.length);
        int bh = Math.max(14, step - 2);
        int x = panelX + 8;
        int y = panelY + HEADER_H + 8;
        for (Section s : all) {
            StyledButton b = new StyledButton(x, y, SIDEBAR_W - 16, bh, s.label, () -> openSection(s));
            b.look(s == section ? StyledButton.Look.SELECTED
                    : s.available() ? StyledButton.Look.NORMAL : StyledButton.Look.MUTED);
            add(b);
            if (!s.available()) {
                String tag = "P" + s.phase;
                overlay(tag, x + SIDEBAR_W - 16 - 6 - font.width(tag), y + (bh - 8) / 2, Theme.MUTED);
            }
            y += step;
        }
    }

    void openSection(Section s) {
        section = s;
        lastSection = s;
        page = createPage(s);
        rebuildPending = true;
    }

    // ------------------------------------------------------------------ helpers for pages

    Font font() {
        return font;
    }

    void rebuild() {
        rebuildPending = true;
    }

    void closeGui() {
        Minecraft.getInstance().setScreenAndShow(null);
    }

    <T extends AbstractWidget> T add(T widget) {
        return addRenderableWidget(widget);
    }

    StyledButton button(int x, int y, int w, int h, String text, Runnable action) {
        return add(new StyledButton(x, y, w, h, text, action));
    }

    /** Text drawn behind the widgets. */
    void label(String text, int x, int y, int color) {
        labels.add(new Label(text, x, y, color));
    }

    /** Text drawn in front of the widgets. */
    void overlay(String text, int x, int y, int color) {
        overlays.add(new Label(text, x, y, color));
    }

    void rect(int x, int y, int w, int h, int color) {
        rects.add(new Rect(x, y, w, h, color));
    }

    /** Shows greyed placeholder text inside an edit box while it is empty. */
    void hint(EditBox box, String text) {
        hints.add(new Hint(box, text));
    }

    /** Cuts text with an ellipsis so it fits in {@code maxWidth} pixels. */
    String fit(String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        String s = text;
        while (s.length() > 1 && font.width(s + "...") > maxWidth) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "...";
    }

    void section(String title, int x, int y, int w) {
        label(title, x, y, Theme.MUTED);
        rect(x, y + 10, w, 1, Theme.BORDER);
    }

    /** A "label  [-] value [+]" row. */
    void stepper(int x, int y, int w, String text, String value, int valueW, Runnable dec, Runnable inc) {
        int bw = 16;
        int total = bw + 2 + valueW + 2 + bw;
        int bx = x + w - total;
        label(fit(text, Math.max(10, w - total - 6)), x, y + 5, Theme.TEXT);
        rect(bx + bw + 2, y, valueW, ROW, Theme.FIELD);
        String v = fit(value, valueW - 6);
        label(v, bx + bw + 2 + (valueW - font.width(v)) / 2, y + 5, Theme.ACCENT);
        button(bx, y, bw, ROW, "-", dec);
        button(bx + bw + 2 + valueW + 2, y, bw, ROW, "+", inc);
    }

    /** A "label  [ON/OFF]" row. */
    void toggleRow(int x, int y, int w, String text, boolean on, Consumer<Boolean> onChange) {
        label(fit(text, Math.max(10, w - 52)), x, y + 5, Theme.TEXT);
        StyledButton b = button(x + w - 44, y, 44, ROW, on ? "ON" : "OFF", () -> {
            onChange.accept(!on);
            rebuild();
        });
        b.look(on ? StyledButton.Look.SELECTED : StyledButton.Look.NORMAL);
    }

    Project project() {
        return ReverieRuntime.get().active();
    }

    int rowHeight() {
        return ROW;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        ReverieRuntime rt = ReverieRuntime.get();
        boolean listPage = section == Section.PROJECTS || section == Section.SETTINGS;
        Object key = page == null ? null : page.stateKey();
        boolean keyChanged = !java.util.Objects.equals(key, seenKey);
        if (rebuildPending || keyChanged || (listPage && rt.listVersion() != seenListVersion)) {
            seenKey = key;
            seenListVersion = rt.listVersion();
            rebuildPending = false;
            rebuildAll();
        }

        float fade = Math.min(1f, (System.currentTimeMillis() - openedAt) / 160f);
        g.fill(0, 0, width, height, Theme.fade(Theme.DIM, fade));
        g.fill(panelX, panelY, panelX + panelW, panelY + panelH, Theme.fade(Theme.PANEL, fade));
        g.fill(panelX, panelY, panelX + SIDEBAR_W, panelY + panelH, Theme.fade(Theme.SIDEBAR, fade));
        g.fill(panelX, panelY, panelX + panelW, panelY + HEADER_H, Theme.fade(Theme.HEADER, fade));
        Theme.outline(g, panelX, panelY, panelW, panelH, Theme.fade(Theme.BORDER, fade));
        g.fill(panelX, panelY + HEADER_H, panelX + panelW, panelY + HEADER_H + 1, Theme.fade(Theme.ACCENT_DIM, fade));

        g.text(font, "REVERIE", panelX + 10, panelY + 9, Theme.ACCENT, true);
        g.text(font, "studio", panelX + 10 + font.width("REVERIE ") + 2, panelY + 9, Theme.MUTED, true);
        Project p = rt.active();
        String chip = p == null ? "no project open" : p.name();
        chip = fit(chip, 200);
        g.text(font, chip, panelX + panelW - 10 - font.width(chip), panelY + 9, p == null ? Theme.MUTED : Theme.TEXT, true);
        String toast = rt.toastText();
        if (toast != null) {
            String t = fit(toast, panelW - SIDEBAR_W - 260);
            g.text(font, t, panelX + SIDEBAR_W + 12, panelY + 9, Theme.WARN, true);
        }

        for (Rect r : rects) {
            g.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), r.color());
        }
        for (Label l : labels) {
            g.text(font, l.text(), l.x(), l.y(), l.color(), true);
        }

        super.extractRenderState(g, mouseX, mouseY, delta);

        for (Hint h : hints) {
            if (h.box().getValue().isEmpty()) {
                g.text(font, h.text(), h.box().getX() + 4, h.box().getY() + 5, Theme.MUTED, false);
            }
        }
        for (Label l : overlays) {
            g.text(font, l.text(), l.x(), l.y(), l.color(), true);
        }
    }
}
