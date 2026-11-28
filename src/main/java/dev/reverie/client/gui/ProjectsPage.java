package dev.reverie.client.gui;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.core.project.Project;
import dev.reverie.core.project.ProjectInfo;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Create / open / save / rename / duplicate / delete projects, with crash-recovery prompts. */
final class ProjectsPage extends Page {

    private static String createText = "";

    private String renaming;        // folder being renamed
    private String renameText = "";
    private String confirmDelete;   // folder awaiting a second click
    private int pageIndex;

    ProjectsPage(ReverieScreen ui) {
        super(ui);
    }

    @Override
    void build(int x, int y, int w, int h) {
        ReverieRuntime rt = ReverieRuntime.get();
        Project active = rt.active();
        int cy = y;

        // ---- create
        EditBox create = new EditBox(ui.font(), x, cy, w - 128, 18, Component.literal("Project name"));
        create.setMaxLength(48);
        create.setValue(createText);
        create.setResponder(s -> createText = s);
        ui.add(create);
        ui.hint(create, "New project name (optional)");
        ui.button(x + w - 122, cy, 122, 18, "Create project", () -> {
            rt.createProject(createText);
            createText = "";
            ui.rebuild();
        });
        cy += 26;

        // ---- active project
        if (active != null) {
            ui.label(ui.fit("Open: " + active.name() + "  -  " + Fmt.plural(active.paths().size(), "path", "paths")
                    + ", " + Fmt.plural(active.players().size(), "player", "players"), w - 180), x, cy + 5, Theme.TEXT);
            ui.button(x + w - 172, cy, 84, 18, "Save now", rt::saveActive);
            ui.button(x + w - 84, cy, 84, 18, "Close", () -> {
                rt.closeActive(true);
                ui.rebuild();
            });
        } else {
            ui.label("No project is open. Create one or open one below.", x, cy + 5, Theme.MUTED);
        }
        cy += 26;

        // ---- list
        ui.section("PROJECTS", x, cy, w);
        cy += 16;
        List<ProjectInfo> list = rt.projectList();
        if (rt.listError() != null) {
            ui.label(ui.fit(rt.listError(), w), x, cy, Theme.BAD);
            cy += 14;
        }
        if (list.isEmpty()) {
            ui.label(rt.listLoading() ? "Loading..." : "No projects yet.", x, cy, Theme.MUTED);
            return;
        }

        int rowH = 24;
        int footer = 40;
        int perPage = Math.max(1, (h - (cy - y) - footer) / rowH);
        int pages = (list.size() + perPage - 1) / perPage;
        pageIndex = Math.max(0, Math.min(pageIndex, pages - 1));
        int from = pageIndex * perPage;
        int to = Math.min(list.size(), from + perPage);

        for (int i = from; i < to; i++) {
            ProjectInfo p = list.get(i);
            boolean isActive = active != null && p.folder().equals(active.folder());
            ui.rect(x, cy, w, rowH - 2, isActive ? Theme.ACCENT_DIM : Theme.FIELD);
            if (p.folder().equals(renaming)) {
                EditBox box = new EditBox(ui.font(), x + 4, cy + 2, w - 180, 18, Component.literal("Name"));
                box.setMaxLength(48);
                box.setValue(renameText);
                box.setResponder(s -> renameText = s);
                ui.add(box);
                String folder = p.folder();
                ui.button(x + w - 170, cy + 2, 80, 18, "OK", () -> {
                    rt.renameProject(folder, renameText);
                    renaming = null;
                    ui.rebuild();
                });
                ui.button(x + w - 86, cy + 2, 82, 18, "Cancel", () -> {
                    renaming = null;
                    ui.rebuild();
                });
            } else {
                String info = Fmt.plural(p.pathCount(), "path", "paths") + "  " + Fmt.bytes(p.sizeBytes())
                        + "  " + Fmt.ago(p.modifiedAt()) + (p.recoverable() ? "  - unsaved autosave found" : "");
                ui.label(ui.fit(p.name(), w - 380), x + 6, cy + 4, Theme.TEXT);
                ui.label(ui.fit(info, 300), x + 6, cy + 13, Theme.MUTED);
                int bx = x + w - 4;
                bx -= 52;
                String folder = p.folder();
                boolean sure = folder.equals(confirmDelete);
                StyledButton del = ui.button(bx, cy + 2, 52, 18, sure ? "Sure?" : "Delete", () -> {
                    if (folder.equals(confirmDelete)) {
                        confirmDelete = null;
                        rt.deleteProject(folder);
                    } else {
                        confirmDelete = folder;
                    }
                    ui.rebuild();
                });
                del.look(StyledButton.Look.DANGER);
                bx -= 48;
                ui.button(bx, cy + 2, 46, 18, "Copy", () -> rt.duplicateProject(folder));
                bx -= 56;
                ui.button(bx, cy + 2, 54, 18, "Rename", () -> {
                    renaming = folder;
                    renameText = p.name();
                    confirmDelete = null;
                    ui.rebuild();
                });
                bx -= 50;
                ui.button(bx, cy + 2, 48, 18, "Open", () -> rt.openProject(folder))
                        .enabled(!isActive);
                if (p.recoverable()) {
                    bx -= 78;
                    ui.button(bx, cy + 2, 76, 18, "Recover", () -> rt.recoverProject(folder))
                            .look(StyledButton.Look.SELECTED);
                    ui.button(bx - 62, cy + 2, 60, 18, "Dismiss", () -> rt.discardRecovery(folder));
                }
            }
            cy += rowH;
        }

        long total = 0;
        for (ProjectInfo p : list) {
            total += p.sizeBytes();
        }
        int fy = y + h - 16;
        ui.label(Fmt.plural(list.size(), "project", "projects") + ", " + Fmt.bytes(total) + " on disk", x, fy + 5, Theme.MUTED);
        if (pages > 1) {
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
