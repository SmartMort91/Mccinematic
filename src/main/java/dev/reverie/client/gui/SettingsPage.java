package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.core.settings.ReverieSettings;
import dev.reverie.core.util.MathUtil;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Autosave, backups, worker threads, camera defaults and the projects folder. */
final class SettingsPage extends Page {

    private static String rootText;
    private String rootError;

    SettingsPage(ReverieScreen ui) {
        super(ui);
    }

    @Override
    void build(int x, int y, int w, int h) {
        ReverieRuntime rt = ReverieRuntime.get();
        ReverieSettings s = rt.settings();
        int row = ui.rowHeight() + 4;
        int gap = 18;
        int colW = (w - gap) / 2;
        int rx = x + colW + gap;
        int cy = y;

        ui.section("PROJECTS & SAFETY", x, cy, colW);
        cy += 16;
        ui.toggleRow(x, cy, colW, "Autosave", s.autosaveEnabled, on -> {
            s.autosaveEnabled = on;
            rt.settingsChanged();
        });
        cy += row;
        ui.stepper(x, cy, colW, "Autosave every", s.autosaveIntervalSeconds + " s", 50,
                () -> {
                    s.autosaveIntervalSeconds = MathUtil.clamp(s.autosaveIntervalSeconds - 15, 15, 600);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.autosaveIntervalSeconds = MathUtil.clamp(s.autosaveIntervalSeconds + 15, 15, 600);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        cy += row;
        ui.stepper(x, cy, colW, "Autosaves kept", String.valueOf(s.autosaveKeep), 50,
                () -> {
                    s.autosaveKeep = MathUtil.clamp(s.autosaveKeep - 1, 1, 50);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.autosaveKeep = MathUtil.clamp(s.autosaveKeep + 1, 1, 50);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        cy += row;
        ui.stepper(x, cy, colW, "Backups kept", String.valueOf(s.backupsKeep), 50,
                () -> {
                    s.backupsKeep = MathUtil.clamp(s.backupsKeep - 1, 1, 50);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.backupsKeep = MathUtil.clamp(s.backupsKeep + 1, 1, 50);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        cy += row + 6;

        ui.section("PROJECTS FOLDER", x, cy, colW);
        cy += 16;
        if (rootText == null) {
            rootText = s.projectsRoot;
        }
        EditBox box = new EditBox(ui.font(), x, cy, colW, 18, Component.literal("Projects folder"));
        box.setMaxLength(260);
        box.setValue(rootText);
        box.setResponder(t -> rootText = t);
        ui.add(box);
        ui.hint(box, "Default: " + rt.defaultRoot());
        cy += 22;
        ui.button(x, cy, 90, 18, "Apply", () -> {
            rootError = rt.changeProjectsRoot(rootText);
            if (rootError == null) {
                rootText = rt.settings().projectsRoot;
            }
            ui.rebuild();
        });
        ui.button(x + 96, cy, 110, 18, "Use default", () -> {
            rootText = "";
            rootError = rt.changeProjectsRoot("");
            ui.rebuild();
        });
        if (rootError != null) {
            ui.label(ui.fit(rootError, colW - 212), x + 212, cy + 5, Theme.BAD);
        }
        cy += 22;
        ui.label(ui.fit("Existing projects are never moved or deleted when the folder changes.", colW), x, cy, Theme.MUTED);

        // ---- right column
        int ry = y;
        ui.section("CAMERA", rx, ry, colW);
        ry += 16;
        ui.stepper(rx, ry, colW, "Freecam speed", String.format(Locale.ROOT, "%.2fx", s.freecamSpeed), 56,
                () -> {
                    s.freecamSpeed = MathUtil.clamp(s.freecamSpeed - 0.25, 0.1, 8.0);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.freecamSpeed = MathUtil.clamp(s.freecamSpeed + 0.25, 0.1, 8.0);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        ry += row;
        ui.stepper(rx, ry, colW, "Freecam smoothing", String.format(Locale.ROOT, "%.1f", s.freecamSmoothing), 56,
                () -> {
                    s.freecamSmoothing = MathUtil.clamp(s.freecamSmoothing - 0.1, 0.0, 1.0);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.freecamSmoothing = MathUtil.clamp(s.freecamSmoothing + 0.1, 0.0, 1.0);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        ry += row;
        ui.stepper(rx, ry, colW, "Seconds per keyframe", String.format(Locale.ROOT, "%.1f", s.keyframeInterval), 56,
                () -> {
                    s.keyframeInterval = MathUtil.clamp(s.keyframeInterval - 0.5, 0.5, 30.0);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.keyframeInterval = MathUtil.clamp(s.keyframeInterval + 0.5, 0.5, 30.0);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        ry += row;
        ui.toggleRow(rx, ry, colW, "On-screen hints", s.hudHints, on -> {
            s.hudHints = on;
            rt.settingsChanged();
        });
        ry += row + 6;

        ui.section("BACKGROUND WORK", rx, ry, colW);
        ry += 16;
        int cores = Runtime.getRuntime().availableProcessors();
        String threads = s.workerThreads <= 0 ? "Auto (" + s.resolvedWorkerThreads(cores) + ")" : String.valueOf(s.workerThreads);
        ui.stepper(rx, ry, colW, "Worker threads", threads, 70,
                () -> {
                    s.workerThreads = Math.max(0, s.workerThreads - 1);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.workerThreads = Math.min(16, s.workerThreads + 1);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        ry += row;
        ui.stepper(rx, ry, colW, "Scan speed (columns/tick)", String.valueOf(s.scanColumnsPerTick), 56,
                () -> {
                    s.scanColumnsPerTick = MathUtil.clamp(s.scanColumnsPerTick - 100, 100, 4000);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    s.scanColumnsPerTick = MathUtil.clamp(s.scanColumnsPerTick + 100, 100, 4000);
                    rt.settingsChanged();
                    ui.rebuild();
                });
        ry += row;
        var sched = rt.scheduler();
        ui.label("Running " + sched.activeTasks().size() + ", queued " + sched.queuedCount()
                + ", threads " + sched.threadCount(), rx, ry, Theme.MUTED);
        ry += 18;

        StyledButton reset = ui.button(rx, ry, colW, 18, "Reset settings to defaults", () -> {
            rt.resetSettings();
            rootText = null;
            ui.rebuild();
        });
        reset.look(StyledButton.Look.DANGER);
    }
}
