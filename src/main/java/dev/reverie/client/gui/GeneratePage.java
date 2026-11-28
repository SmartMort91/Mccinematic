package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.client.director.DirectorService;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.director.EditPlan;
import dev.reverie.core.director.PlannedShot;
import dev.reverie.core.director.RegenMode;
import dev.reverie.core.project.Project;
import dev.reverie.core.util.MathUtil;
import net.minecraft.client.Minecraft;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Generate an edit from the world around you (terrain, markers, selected players), then preview and regenerate
 * individual shots. Music analysis is Phase 3, so the length is chosen here for now.
 */
final class GeneratePage extends Page {

    private static final Set<ShotStyle> selected = EnumSet.noneOf(ShotStyle.class);
    private static boolean initialised;
    private static int seconds = 60;
    private static RegenMode regenMode = RegenMode.CAMERA_ONLY;

    private int pageIndex;

    GeneratePage(ReverieScreen ui) {
        super(ui);
        if (!initialised) {
            selected.addAll(List.of(ShotStyle.generatableStyles()));
            initialised = true;
        }
    }

    @Override
    Object stateKey() {
        ReverieRuntime rt = ReverieRuntime.get();
        DirectorService d = rt.director();
        Project p = rt.active();
        EditPlan plan = p == null ? null : p.edit();
        int versions = 0;
        if (plan != null) {
            for (PlannedShot s : plan.shots()) {
                versions += s.versions().size() * 31 + s.activeIndex();
            }
        }
        return d.state() + "|" + d.message() + "|" + (int) (d.progress() * 20) + "|"
                + (plan == null ? 0 : System.identityHashCode(plan)) + "|" + versions + "|" + (p == null ? 0 : System.identityHashCode(p));
    }

    @Override
    void build(int x, int y, int w, int h) {
        ReverieRuntime rt = ReverieRuntime.get();
        DirectorService dir = rt.director();
        Minecraft mc = Minecraft.getInstance();
        Project project = rt.active();
        int leftW = 250;
        int gap = 14;
        int rx = x + leftW + gap;
        int rw = w - leftW - gap;

        // ---------------------------------------------------------------- left: inputs
        int cy = y;
        ui.section("SHOT TYPES", x, cy, leftW);
        cy += 14;
        ShotStyle[] styles = ShotStyle.generatableStyles();
        int bw = (leftW - 6) / 2;
        for (int i = 0; i < styles.length; i++) {
            ShotStyle st = styles[i];
            int bx = x + (i % 2) * (bw + 6);
            int by = cy + (i / 2) * 20;
            StyledButton b = ui.button(bx, by, bw, 18, ui.fit(st.label(), bw - 8), () -> {
                if (!selected.remove(st)) {
                    selected.add(st);
                }
                ui.rebuild();
            });
            b.look(selected.contains(st) ? StyledButton.Look.SELECTED : StyledButton.Look.MUTED);
        }
        cy += ((styles.length + 1) / 2) * 20 + 2;
        ui.button(x, cy, bw, 16, "All", () -> {
            selected.addAll(List.of(styles));
            ui.rebuild();
        });
        ui.button(x + bw + 6, cy, bw, 16, "None", () -> {
            selected.clear();
            ui.rebuild();
        });
        cy += 24;

        ui.stepper(x, cy, leftW, "Edit length", seconds + " s", 52,
                () -> {
                    seconds = MathUtil.clamp(seconds - 10, 10, 180);
                    ui.rebuild();
                },
                () -> {
                    seconds = MathUtil.clamp(seconds + 10, 10, 180);
                    ui.rebuild();
                });
        cy += 22;
        var settings = rt.settings();
        ui.stepper(x, cy, leftW, "Scan radius", settings.analysisRadius + " m", 52,
                () -> {
                    settings.analysisRadius = MathUtil.clamp(settings.analysisRadius - 16, 32, 192);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    settings.analysisRadius = MathUtil.clamp(settings.analysisRadius + 16, 32, 192);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        cy += 26;

        if (dir.busy()) {
            ui.button(x, cy, leftW, 22, "Cancel", () -> {
                dir.cancel();
                ui.rebuild();
            }).look(StyledButton.Look.DANGER);
        } else {
            boolean ok = project != null && mc.level != null && !selected.isEmpty();
            ui.button(x, cy, leftW, 22, "GENERATE EDIT", () -> {
                String err = dir.generate(mc, EnumSet.copyOf(selected), seconds);
                if (err != null) {
                    rt.toast(err);
                }
                ui.rebuild();
            }).enabled(ok).look(StyledButton.Look.SELECTED);
        }
        cy += 28;

        String status = dir.message();
        if (dir.state() == DirectorService.State.SCANNING) {
            status += " " + Math.round(dir.progress() * 100) + "%";
        }
        if (!status.isEmpty()) {
            ui.label(ui.fit(status, leftW), x, cy, dir.busy() ? Theme.WARN : Theme.TEXT);
            cy += 12;
        }
        String[] hints = {
                project == null ? "Open a project first (Projects)." : null,
                mc.level == null ? "Join a world to analyse it." : null,
                selected.isEmpty() ? "Select at least one shot type." : null,
                "Uses markers (Locations) and players (Players).",
                "Only loaded chunks are scanned. Music: Phase 3."
        };
        for (String hnt : hints) {
            if (hnt != null) {
                ui.label(ui.fit(hnt, leftW), x, cy, Theme.MUTED);
                cy += 11;
            }
        }

        // ---------------------------------------------------------------- right: generated shots
        int ry = y;
        ui.section("GENERATED SHOTS", rx, ry, rw);
        ry += 14;
        EditPlan plan = project == null ? null : project.edit();
        if (plan == null || plan.shots().isEmpty()) {
            ui.label("Nothing generated yet.", rx, ry + 2, Theme.MUTED);
            return;
        }
        ui.label(ui.fit(plan.shots().size() + " shots, " + Math.round(plan.totalDuration()) + " s total", rw - 80),
                rx, ry + 5, Theme.TEXT);
        ui.button(rx + rw - 76, ry, 76, 18, "Clear edit", () -> {
            dir.clearEdit();
            ui.rebuild();
        }).look(StyledButton.Look.DANGER);
        ry += 22;
        ui.stepper(rx, ry, rw, "Regenerate mode", regenMode.label(), 132,
                () -> {
                    regenMode = regenMode.previous();
                    ui.rebuild();
                },
                () -> {
                    regenMode = regenMode.next();
                    ui.rebuild();
                });
        ry += 24;

        int rowH = 26;
        int perPage = Math.max(1, (h - (ry - y) - 22) / rowH);
        int pages = (plan.shots().size() + perPage - 1) / perPage;
        pageIndex = Math.max(0, Math.min(pageIndex, pages - 1));
        int from = pageIndex * perPage;
        int to = Math.min(plan.shots().size(), from + perPage);
        for (int i = from; i < to; i++) {
            PlannedShot s = plan.shots().get(i);
            final int idx = i;
            ui.rect(rx, ry, rw, rowH - 2, Theme.FIELD);
            int textW = rw - 176;
            ui.label(ui.fit((i + 1) + ". " + s.style().label() + "  " + Math.round(s.duration()) + "s", textW),
                    rx + 5, ry + 3, Theme.TEXT);
            ui.label(ui.fit(s.role().name().toLowerCase() + " - " + s.scene().label(), textW), rx + 5, ry + 13, Theme.MUTED);
            int bx = rx + rw - 172;
            ui.button(bx, ry + 3, 36, 18, "Play", () -> {
                if (dir.previewShot(mc, idx)) {
                    ui.closeGui();
                } else {
                    rt.toast("Could not preview (join a world first)");
                }
            }).enabled(mc.level != null);
            ui.button(bx + 38, ry + 3, 44, 18, "Regen", () -> {
                String err = dir.regenerate(mc, idx, regenMode);
                if (err != null) {
                    rt.toast(err);
                }
                ui.rebuild();
            }).enabled(!dir.busy() && mc.level != null);
            int n = s.versions().size();
            ui.button(bx + 84, ry + 3, 16, 18, "<", () -> dir.setActiveVersion(idx, s.activeIndex() - 1))
                    .enabled(s.activeIndex() > 0);
            String ver = (s.activeIndex() + 1) + "/" + n;
            ui.label(ver, bx + 102 + (28 - ui.font().width(ver)) / 2, ry + 8, Theme.ACCENT);
            ui.button(bx + 130, ry + 3, 16, 18, ">", () -> dir.setActiveVersion(idx, s.activeIndex() + 1))
                    .enabled(s.activeIndex() < n - 1);
            ui.button(bx + 148, ry + 3, 24, 18, "Keep", () -> {
                dir.keepOnlyActive(idx);
                ui.rebuild();
            }).enabled(n > 1);
            ry += rowH;
        }
        if (pages > 1) {
            int fy = y + h - 18;
            ui.button(rx + rw - 120, fy, 24, 18, "<", () -> {
                pageIndex--;
                ui.rebuild();
            }).enabled(pageIndex > 0);
            String pg = (pageIndex + 1) + "/" + pages;
            ui.label(pg, rx + rw - 90 + (50 - ui.font().width(pg)) / 2, fy + 5, Theme.TEXT);
            ui.button(rx + rw - 24, fy, 24, 18, ">", () -> {
                pageIndex++;
                ui.rebuild();
            }).enabled(pageIndex < pages - 1);
        }
    }
}
