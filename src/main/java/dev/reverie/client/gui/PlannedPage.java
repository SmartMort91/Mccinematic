package dev.reverie.client.gui;

/** Honest placeholder for a section that a later phase delivers: describes the plan, offers no fake controls. */
final class PlannedPage extends Page {

    private final Section section;

    PlannedPage(ReverieScreen ui, Section section) {
        super(ui);
        this.section = section;
    }

    @Override
    void build(int x, int y, int w, int h) {
        ui.label("Arrives in Phase " + section.phase, x, y, Theme.WARN);
        int ly = y + 18;
        for (String line : section.planned()) {
            ui.label(line, x, ly, Theme.TEXT);
            ly += 12;
        }
        ui.label("Nothing here is clickable yet - it is not built, not a mock-up.", x, ly + 8, Theme.MUTED);
    }
}
