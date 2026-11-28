package dev.reverie.client.gui;

/** Landing page: says plainly what works today and links to it. One-click generation arrives in Phase 2. */
final class GeneratePage extends Page {

    GeneratePage(ReverieScreen ui) {
        super(ui);
    }

    @Override
    void build(int x, int y, int w, int h) {
        ui.label("GENERATE EDIT arrives in Phase 2", x, y, Theme.WARN);
        ui.label("It needs the world analysis and cinematic director (Phase 2) and music analysis (Phase 3).", x, y + 14, Theme.MUTED);

        int ly = y + 38;
        ui.label("What you can do today:", x, ly, Theme.TEXT);
        String[] today = {
                "- Fly with a smooth freecam (F8) and record camera paths with keyframes (F9, play with F10)",
                "- Generate 8 cinematic shot presets (orbit, dolly, crane, slow zoom, pan, flyover, overhead, aerial reveal)",
                "- Frame a chosen player and keep them tracked live during a preview",
                "- Choose players and their roles for the project",
                "- Change time of day and weather on your screen (World)",
                "- Create, save, rename, duplicate and delete projects with autosave and crash recovery"
        };
        ly += 16;
        for (String line : today) {
            ui.label(ui.fit(line, w), x, ly, Theme.TEXT);
            ly += 12;
        }

        int by = ly + 12;
        ui.button(x, by, 110, 20, "Open Camera", () -> ui.openSection(Section.CAMERA));
        ui.button(x + 118, by, 110, 20, "Open World", () -> ui.openSection(Section.WORLD));
        ui.button(x + 236, by, 110, 20, "Open Projects", () -> ui.openSection(Section.PROJECTS));
    }
}
