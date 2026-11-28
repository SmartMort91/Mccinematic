package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.project.Marker;
import dev.reverie.core.project.MarkerType;
import dev.reverie.core.project.Project;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** Cinematic location markers: save where you are looking, then tell the director how important it is. */
final class LocationsPage extends Page {

    private static MarkerType newType = MarkerType.BEST_VIEWPOINT;

    private String renaming;
    private String renameText = "";
    private String confirmDelete;
    private int pageIndex;

    LocationsPage(ReverieScreen ui) {
        super(ui);
    }

    @Override
    void build(int x, int y, int w, int h) {
        ReverieRuntime rt = ReverieRuntime.get();
        Minecraft mc = Minecraft.getInstance();
        Project project = rt.active();
        if (project == null) {
            ui.label("Open or create a project (Projects) to save locations.", x, y, Theme.MUTED);
            return;
        }

        int cy = y;
        ui.stepper(x, cy, w - 140, "New marker type", newType.label(), 130,
                () -> {
                    MarkerType[] v = MarkerType.values();
                    newType = v[Math.floorMod(newType.ordinal() - 1, v.length)];
                    ui.rebuild();
                },
                () -> {
                    newType = newType.next();
                    ui.rebuild();
                });
        ui.button(x + w - 130, cy, 130, 18, "Save marker here", () -> {
            rt.addMarker(mc, newType);
            ui.rebuild();
        }).enabled(mc.level != null).look(StyledButton.Look.SELECTED);
        cy += 22;
        ui.label(ui.fit("Saves your camera position and view direction. The director films what you were looking at.", w),
                x, cy, Theme.MUTED);
        cy += 18;

        ui.section("MARKERS", x, cy, w);
        cy += 16;
        List<Marker> list = project.markers();
        if (list.isEmpty()) {
            ui.label("No markers yet. Fly to a spot you want in the edit and save one.", x, cy, Theme.MUTED);
            return;
        }

        int rowH = 40;
        int perPage = Math.max(1, (h - (cy - y) - 22) / rowH);
        int pages = (list.size() + perPage - 1) / perPage;
        pageIndex = Math.max(0, Math.min(pageIndex, pages - 1));
        int from = pageIndex * perPage;
        int to = Math.min(list.size(), from + perPage);

        for (int i = from; i < to; i++) {
            Marker m = list.get(i);
            ui.rect(x, cy, w, rowH - 3, Theme.FIELD);
            // line 1: name / rename
            if (m.id().equals(renaming)) {
                EditBox box = new EditBox(ui.font(), x + 4, cy + 3, w - 180, 16, Component.literal("Name"));
                box.setMaxLength(40);
                box.setValue(renameText);
                box.setResponder(s -> renameText = s);
                ui.add(box);
                ui.button(x + w - 170, cy + 3, 80, 16, "OK", () -> {
                    m.setName(renameText);
                    renaming = null;
                    rt.markDirty();
                    ui.rebuild();
                });
                ui.button(x + w - 86, cy + 3, 82, 16, "Cancel", () -> {
                    renaming = null;
                    ui.rebuild();
                });
            } else {
                ui.label(ui.fit(m.name() + "  -  " + String.format(Locale.ROOT, "%.0f, %.0f, %.0f",
                        m.pos().x(), m.pos().y(), m.pos().z()), w - 250), x + 6, cy + 5, m.enabled() ? Theme.TEXT : Theme.MUTED);
                int bx = x + w - 4;
                bx -= 52;
                boolean sure = m.id().equals(confirmDelete);
                ui.button(bx, cy + 3, 52, 16, sure ? "Sure?" : "Delete", () -> {
                    if (m.id().equals(confirmDelete)) {
                        confirmDelete = null;
                        project.removeMarker(m.id());
                        rt.markDirty();
                    } else {
                        confirmDelete = m.id();
                    }
                    ui.rebuild();
                }).look(StyledButton.Look.DANGER);
                bx -= 56;
                ui.button(bx, cy + 3, 54, 16, "Rename", () -> {
                    renaming = m.id();
                    renameText = m.name();
                    ui.rebuild();
                });
                bx -= 50;
                ui.button(bx, cy + 3, 48, 16, m.enabled() ? "Use: ON" : "Use: OFF", () -> {
                    m.setEnabled(!m.enabled());
                    rt.markDirty();
                    ui.rebuild();
                }).look(m.enabled() ? StyledButton.Look.SELECTED : StyledButton.Look.NORMAL);
            }
            // line 2: type, priority, preferred style
            int by = cy + 21;
            ui.button(x + 4, by, 112, 16, ui.fit(m.type().label(), 104), () -> {
                m.setType(m.type().next());
                rt.markDirty();
                ui.rebuild();
            });
            ui.button(x + 120, by, 16, 16, "-", () -> {
                m.setPriority(m.priority() - 1);
                rt.markDirty();
                ui.rebuild();
            });
            String pr = "Priority " + m.priority();
            ui.rect(x + 138, by, 70, 16, Theme.PANEL);
            ui.label(pr, x + 138 + (70 - ui.font().width(pr)) / 2, by + 4, Theme.ACCENT);
            ui.button(x + 210, by, 16, 16, "+", () -> {
                m.setPriority(m.priority() + 1);
                rt.markDirty();
                ui.rebuild();
            });
            String pref = m.preferredStyle() == null ? "Style: any" : m.preferredStyle().label();
            ui.button(x + 232, by, Math.min(170, w - 236), 16, ui.fit(pref, 160), () -> {
                m.setPreferredStyle(nextStyle(m.preferredStyle()));
                rt.markDirty();
                ui.rebuild();
            });
            cy += rowH;
        }

        if (pages > 1) {
            int fy = y + h - 18;
            ui.button(x + w - 120, fy, 24, 18, "<", () -> {
                pageIndex--;
                ui.rebuild();
            }).enabled(pageIndex > 0);
            String pg = (pageIndex + 1) + "/" + pages;
            ui.label(pg, x + w - 90 + (50 - ui.font().width(pg)) / 2, fy + 5, Theme.TEXT);
            ui.button(x + w - 24, fy, 24, 18, ">", () -> {
                pageIndex++;
                ui.rebuild();
            }).enabled(pageIndex < pages - 1);
        }
    }

    /** null (any) -> first generatable style -> ... -> null. */
    private static ShotStyle nextStyle(ShotStyle cur) {
        ShotStyle[] all = ShotStyle.generatableStyles();
        if (cur == null) {
            return all[0];
        }
        for (int i = 0; i < all.length; i++) {
            if (all[i] == cur) {
                return i + 1 < all.length ? all[i + 1] : null;
            }
        }
        return null;
    }
}
