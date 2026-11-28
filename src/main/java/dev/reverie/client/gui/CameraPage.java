package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.client.camera.CameraController;
import dev.reverie.client.world.PlayerLookup;
import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.ShotSettings;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.project.Project;
import dev.reverie.core.snapshot.PlayerSnapshot;
import dev.reverie.core.util.MathUtil;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Locale;

/** Freecam, keyframe paths, and shot-preset generation. */
final class CameraPage extends Page {

    private static ShotStyle style = ShotStyle.ORBIT;
    private static String subjectUuid; // null = the point straight ahead

    CameraPage(ReverieScreen ui) {
        super(ui);
    }

    private static String num(double v, int decimals) {
        return String.format(Locale.ROOT, "%." + decimals + "f", v);
    }

    @Override
    void build(int x, int y, int w, int h) {
        ReverieRuntime rt = ReverieRuntime.get();
        Minecraft mc = Minecraft.getInstance();
        Project project = rt.active();
        int gap = 18;
        int colW = (w - gap) / 2;
        int rx = x + colW + gap;

        buildLeft(rt, mc, project, x, y, colW);
        buildRight(rt, mc, project, rx, y, colW);
    }

    // ------------------------------------------------------------------ left: freecam + paths

    private void buildLeft(ReverieRuntime rt, Minecraft mc, Project project, int x, int y, int w) {
        int cy = y;
        int row = ui.rowHeight() + 4;

        ui.section("FREECAM", x, cy, w);
        cy += 16;
        boolean inWorld = mc.level != null;
        String freecamText = CameraController.mode() == CameraController.Mode.FREECAM ? "Leave freecam (F8)" : "Enter freecam (F8)";
        ui.button(x, cy, w, 20, freecamText, () -> {
            ui.closeGui();
            CameraController.toggleFreecam(mc);
        }).enabled(inWorld);
        cy += 26;
        var s = rt.settings();
        ui.stepper(x, cy, w, "Speed", num(s.freecamSpeed, 1) + "x", 46,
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
        cy += row;
        ui.stepper(x, cy, w, "Smoothing", num(s.freecamSmoothing, 1), 46,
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
        cy += row + 6;

        ui.section("CAMERA PATHS", x, cy, w);
        cy += 16;
        if (project == null) {
            ui.label(ui.fit("Open or create a project (Projects) to record paths.", w), x, cy, Theme.MUTED);
            return;
        }

        List<CameraPath> paths = project.paths();
        CameraPath active = project.activePath();
        String name = active == null ? "(none)" : active.name() + "  " + active.size() + " kf  " + Fmt.seconds(active.duration());
        ui.label("Path", x, cy + 5, Theme.TEXT);
        int nameW = w - 60 - 40;
        ui.button(x + 40, cy, 18, 18, "<", () -> cyclePath(rt, project, -1)).enabled(paths.size() > 1);
        ui.rect(x + 60, cy, nameW, 18, Theme.FIELD);
        ui.label(ui.fit(name, nameW - 6), x + 64, cy + 5, Theme.ACCENT);
        ui.button(x + 60 + nameW + 2, cy, 18, 18, ">", () -> cyclePath(rt, project, 1)).enabled(paths.size() > 1);
        cy += row;

        int half = (w - 6) / 2;
        ui.button(x, cy, half, 20, "Add keyframe (F9)", () -> {
            rt.addKeyframe(mc);
            ui.rebuild();
        }).enabled(inWorld);
        boolean playing = CameraController.mode() == CameraController.Mode.PLAYBACK;
        ui.button(x + half + 6, cy, half, 20, playing ? "Stop (F10)" : "Play (F10)", () -> {
            if (!playing) {
                ui.closeGui();
            }
            rt.togglePathPlayback(mc);
        }).enabled(inWorld && (playing || (active != null && active.size() >= 2)));
        cy += 26;

        ui.button(x, cy, half, 18, "New path", () -> {
            CameraPath p = project.addPath(new CameraPath(project.uniquePathName("Path")));
            project.setActivePath(p.id());
            rt.markDirty();
            ui.rebuild();
        });
        ui.button(x + half + 6, cy, half, 18, "Clear keyframes", () -> {
            if (active != null) {
                active.clearKeyframes();
                rt.markDirty();
                ui.rebuild();
            }
        }).enabled(active != null && active.size() > 0);
        cy += 22;
        StyledButton del = ui.button(x, cy, w, 18, "Delete this path", () -> {
            if (active != null) {
                project.removePath(active.id());
                rt.markDirty();
                ui.rebuild();
            }
        });
        del.look(StyledButton.Look.DANGER).enabled(active != null);
        cy += row;

        if (active != null) {
            ui.stepper(x, cy, w, "Easing", active.easing().label(), 90,
                    () -> {
                        active.setEasing(active.easing().previous());
                        rt.markDirty();
                        ui.rebuild();
                    },
                    () -> {
                        active.setEasing(active.easing().next());
                        rt.markDirty();
                        ui.rebuild();
                    });
            cy += row;
        }
        ui.stepper(x, cy, w, "Seconds per keyframe", num(rt.settings().keyframeInterval, 1), 46,
                () -> {
                    rt.settings().keyframeInterval = MathUtil.clamp(rt.settings().keyframeInterval - 0.5, 0.5, 30.0);
                    rt.settingsChanged();
                    ui.rebuild();
                },
                () -> {
                    rt.settings().keyframeInterval = MathUtil.clamp(rt.settings().keyframeInterval + 0.5, 0.5, 30.0);
                    rt.settingsChanged();
                    ui.rebuild();
                });
    }

    private void cyclePath(ReverieRuntime rt, Project project, int dir) {
        List<CameraPath> paths = project.paths();
        if (paths.isEmpty()) {
            return;
        }
        CameraPath cur = project.activePath();
        int i = cur == null ? 0 : Math.max(0, paths.indexOf(cur));
        i = Math.floorMod(i + dir, paths.size());
        project.setActivePath(paths.get(i).id());
        rt.markDirty();
        ui.rebuild();
    }

    // ------------------------------------------------------------------ right: shot presets

    private void buildRight(ReverieRuntime rt, Minecraft mc, Project project, int x, int y, int w) {
        int cy = y;
        int row = ui.rowHeight() + 4;

        ui.section("SHOT PRESETS", x, cy, w);
        cy += 16;
        if (project == null) {
            ui.label(ui.fit("Open or create a project to generate shots.", w), x, cy, Theme.MUTED);
            return;
        }

        ShotStyle[] styles = ShotStyle.generatableStyles();
        ui.stepper(x, cy, w, "Style", style.label(), 100,
                () -> cycleStyle(styles, -1),
                () -> cycleStyle(styles, 1));
        cy += row;

        // subject chooser: point ahead, or a loaded player
        List<PlayerSnapshot> players = PlayerLookup.loadedPlayers(mc);
        String subjectName = "Point ahead";
        if (subjectUuid != null) {
            subjectName = "(not loaded)";
            for (PlayerSnapshot p : players) {
                if (p.uuid().equals(subjectUuid)) {
                    subjectName = p.name();
                }
            }
        }
        ui.stepper(x, cy, w, "Subject", subjectName, 100,
                () -> cycleSubject(players, -1),
                () -> cycleSubject(players, 1));
        cy += row + 4;

        ShotSettings s = project.shotSettings(style).copy();
        cy = settingRow(rt, project, x, cy, w, "Distance", num(s.distance, 0) + " m", s,
                v -> s.distance = v, s.distance, 1.0, ShotSettings.MIN_DISTANCE, ShotSettings.MAX_DISTANCE);
        cy = settingRow(rt, project, x, cy, w, "Height", num(s.height, 0) + " m", s,
                v -> s.height = v, s.height, 1.0, ShotSettings.MIN_HEIGHT, ShotSettings.MAX_HEIGHT);
        cy = settingRow(rt, project, x, cy, w, "Duration", num(s.duration, 0) + " s", s,
                v -> s.duration = v, s.duration, 1.0, ShotSettings.MIN_DURATION, ShotSettings.MAX_DURATION);
        cy = settingRow(rt, project, x, cy, w, "Field of view", num(s.fov, 0), s,
                v -> s.fov = v, s.fov, 5.0, ShotSettings.MIN_FOV, ShotSettings.MAX_FOV);
        cy = settingRow(rt, project, x, cy, w, "Sweep", num(s.sweepDegrees, 0) + " deg", s,
                v -> s.sweepDegrees = v, s.sweepDegrees, 15.0, ShotSettings.MIN_SWEEP, ShotSettings.MAX_SWEEP);

        ui.stepper(x, cy, w, "Easing", s.easing.label(), 90,
                () -> {
                    s.easing = s.easing.previous();
                    save(rt, project, s);
                },
                () -> {
                    s.easing = s.easing.next();
                    save(rt, project, s);
                });
        cy += row;
        ui.toggleRow(x, cy, w, "Follow player live during preview", s.trackLive, on -> {
            s.trackLive = on;
            project.setShotSettings(style, s.clamped());
            rt.markDirty();
        });
        cy += row + 6;

        boolean inWorld = mc.level != null;
        int half = (w - 6) / 2;
        final String subject = subjectUuid;
        ui.button(x, cy, half, 20, "Generate", () -> {
            rt.generateShot(mc, style, subject);
            ui.rebuild();
        }).enabled(inWorld);
        ui.button(x + half + 6, cy, half, 20, "Generate + preview", () -> {
            CameraPath p = rt.generateShot(mc, style, subject);
            if (p != null) {
                ui.closeGui();
                rt.togglePathPlayback(mc);
            }
        }).enabled(inWorld);
        cy += 26;
        ui.label(ui.fit("Shots start from your current view. Enter freecam first to choose the angle.", w), x, cy, Theme.MUTED);
    }

    private int settingRow(ReverieRuntime rt, Project project, int x, int cy, int w, String label, String value,
                           ShotSettings s, java.util.function.DoubleConsumer setter, double current, double step,
                           double min, double max) {
        ui.stepper(x, cy, w, label, value, 62,
                () -> {
                    setter.accept(MathUtil.clamp(current - step, min, max));
                    save(rt, project, s);
                },
                () -> {
                    setter.accept(MathUtil.clamp(current + step, min, max));
                    save(rt, project, s);
                });
        return cy + ui.rowHeight() + 4;
    }

    private void save(ReverieRuntime rt, Project project, ShotSettings s) {
        project.setShotSettings(style, s.clamped());
        rt.markDirty();
        ui.rebuild();
    }

    private void cycleStyle(ShotStyle[] styles, int dir) {
        int i = 0;
        for (int k = 0; k < styles.length; k++) {
            if (styles[k] == style) {
                i = k;
            }
        }
        style = styles[Math.floorMod(i + dir, styles.length)];
        ui.rebuild();
    }

    private void cycleSubject(List<PlayerSnapshot> players, int dir) {
        // index 0 = point ahead, 1.. = loaded players
        int i = 0;
        for (int k = 0; k < players.size(); k++) {
            if (players.get(k).uuid().equals(subjectUuid)) {
                i = k + 1;
            }
        }
        i = Math.floorMod(i + dir, players.size() + 1);
        subjectUuid = i == 0 ? null : players.get(i - 1).uuid();
        ui.rebuild();
    }
}
