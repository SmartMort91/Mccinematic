package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.client.world.WorldController;
import dev.reverie.core.world.WeatherMode;
import dev.reverie.core.world.WorldOverride;

/**
 * Client-side time-of-day slider + preset buttons and weather buttons. Changes only what this client renders;
 * the choice is saved with the open project and re-applied when it is opened.
 */
final class WorldPage extends Page {

    WorldPage(ReverieScreen ui) {
        super(ui);
    }

    @Override
    void build(int x, int y, int w, int h) {
        ReverieRuntime rt = ReverieRuntime.get();
        WorldOverride wo = rt.world();
        int cy = y;

        ui.section("TIME OF DAY", x, cy, w);
        cy += 18;

        if (!WorldController.timeAvailable()) {
            ui.label(ui.fit("Time control is unavailable on this Minecraft build: " + WorldController.timeProblem(), w),
                    x, cy, Theme.BAD);
            cy += 14;
        }

        // The toggle button is updated in place while the slider is dragged (a rebuild would drop the drag).
        StyledButton[] toggle = new StyledButton[1];
        ui.label("Override time of day", x, cy + 5, Theme.TEXT);
        toggle[0] = ui.button(x + w - 44, cy, 44, ui.rowHeight(), wo.timeEnabled() ? "ON" : "OFF", () -> {
            boolean now = !rt.world().timeEnabled();
            rt.updateWorld(o -> o.setTimeEnabled(now));
            ui.rebuild();
        });
        toggle[0].look(wo.timeEnabled() ? StyledButton.Look.SELECTED : StyledButton.Look.NORMAL);
        cy += 24;

        ui.add(new StyledSlider(x, cy, w, 20, 0, WorldOverride.TICKS_PER_DAY - 1, 100, wo.timeTicks(),
                v -> WorldOverride.clockText(v) + "   -   " + WorldOverride.phaseName(v),
                v -> {
                    rt.updateWorld(o -> {
                        o.setTimeTicks(v);
                        o.setTimeEnabled(true); // moving the slider means "use this time"
                    });
                    toggle[0].setMessage(net.minecraft.network.chat.Component.literal("ON"));
                    toggle[0].look(StyledButton.Look.SELECTED);
                }));
        cy += 28;

        int bw = (w - 3 * 6) / 4;
        int bx = x;
        for (WorldOverride.TimePreset p : WorldOverride.TimePreset.values()) {
            boolean current = wo.timeEnabled() && wo.timeTicks() == p.ticks();
            StyledButton b = ui.button(bx, cy, bw, 20, p.label(), () -> {
                rt.updateWorld(o -> {
                    o.setTimeTicks(p.ticks());
                    o.setTimeEnabled(true);
                });
                ui.rebuild();
            });
            b.look(current ? StyledButton.Look.SELECTED : StyledButton.Look.NORMAL);
            bx += bw + 6;
        }
        cy += 30;

        ui.section("WEATHER", x, cy, w);
        cy += 18;
        WeatherMode[] modes = WeatherMode.values();
        bw = (w - (modes.length - 1) * 6) / modes.length;
        bx = x;
        for (WeatherMode m : modes) {
            StyledButton b = ui.button(bx, cy, bw, 20, m.label(), () -> {
                rt.updateWorld(o -> o.setWeather(m));
                ui.rebuild();
            });
            b.look(wo.weather() == m ? StyledButton.Look.SELECTED : StyledButton.Look.NORMAL);
            bx += bw + 6;
        }
        cy += 28;

        if (wo.weather() != WeatherMode.REAL && !WorldController.weatherHookWorking()) {
            ui.label(ui.fit("Weather hook has not run yet - if nothing changes, this build may not support it.", w),
                    x, cy, Theme.WARN);
            cy += 14;
        }

        cy += 6;
        String[] notes = {
                "Client-side only: the server and other players are not affected.",
                "While the time override is on, the clock is frozen at the chosen time (the moon phase is kept).",
                "Turning it off resumes natural time. Thunder darkens the sky and rain; lightning flashes need real thunder.",
                ui.project() == null ? "No project is open: your choice applies now but is not saved." : "Saved with the open project."
        };
        for (String n : notes) {
            ui.label(ui.fit(n, w), x, cy, Theme.MUTED);
            cy += 12;
        }
    }
}
