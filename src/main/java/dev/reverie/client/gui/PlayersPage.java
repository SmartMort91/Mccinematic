package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.client.world.PlayerLookup;
import dev.reverie.core.project.PlayerRole;
import dev.reverie.core.project.PlayerSelection;
import dev.reverie.core.project.Project;
import dev.reverie.core.snapshot.PlayerSnapshot;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pick which players matter for the project and what role each plays. Saved with the project. */
final class PlayersPage extends Page {

    private record Entry(String uuid, String name, boolean loaded) {
    }

    private int pageIndex;

    PlayersPage(ReverieScreen ui) {
        super(ui);
    }

    @Override
    void build(int x, int y, int w, int h) {
        ReverieRuntime rt = ReverieRuntime.get();
        Project project = rt.active();
        if (project == null) {
            ui.label("Open or create a project (Projects) to choose players.", x, y, Theme.MUTED);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Map<String, Entry> entries = new LinkedHashMap<>();
        for (PlayerSnapshot p : PlayerLookup.loadedPlayers(mc)) {
            entries.put(p.uuid(), new Entry(p.uuid(), p.name(), true));
        }
        for (PlayerSelection s : project.players()) {
            entries.putIfAbsent(s.uuid(), new Entry(s.uuid(), s.name(), false));
        }
        List<Entry> list = new ArrayList<>(entries.values());

        int cy = y;
        ui.label(ui.fit("Click a role to cycle it. Roles are saved in the project for the director (Phase 2).", w - 90), x, cy + 5, Theme.MUTED);
        ui.button(x + w - 80, cy, 80, 18, "Refresh", ui::rebuild);
        cy += 26;

        if (list.isEmpty()) {
            ui.label(mc.level == null ? "Join a world to see players." : "No players loaded nearby.", x, cy, Theme.MUTED);
            return;
        }

        int rowH = 24;
        int perPage = Math.max(1, (h - (cy - y) - 24) / rowH);
        int pages = (list.size() + perPage - 1) / perPage;
        pageIndex = Math.max(0, Math.min(pageIndex, pages - 1));
        int from = pageIndex * perPage;
        int to = Math.min(list.size(), from + perPage);

        for (int i = from; i < to; i++) {
            Entry e = list.get(i);
            PlayerRole role = project.roleOf(e.uuid());
            ui.rect(x, cy, w, rowH - 2, Theme.FIELD);
            ui.label(ui.fit(e.name(), w - 260), x + 6, cy + 4, e.loaded() ? Theme.TEXT : Theme.MUTED);
            ui.label(e.loaded() ? "nearby" : "not loaded", x + 6, cy + 13, Theme.MUTED);
            StyledButton b = ui.button(x + w - 190, cy + 2, 186, 18, role.label(), () -> {
                project.setPlayerRole(e.uuid(), e.name(), role.next());
                rt.markDirty();
                ui.rebuild();
            });
            b.look(role == PlayerRole.NONE ? StyledButton.Look.NORMAL : StyledButton.Look.SELECTED);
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
}
