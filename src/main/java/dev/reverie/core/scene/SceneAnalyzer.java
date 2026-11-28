package dev.reverie.core.scene;

import dev.reverie.core.project.Marker;
import dev.reverie.core.project.MarkerType;
import dev.reverie.core.project.PlayerRole;
import dev.reverie.core.util.Vec3d;
import dev.reverie.core.world.TerrainGrid;
import dev.reverie.core.world.TerrainGrid.Surface;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Finds cinematic opportunities in a {@link TerrainGrid}: peaks, cliffs, valleys, open water, shorelines
 * and forests, plus the selected players and the user's location markers. Pure and deterministic.
 *
 * <p>What it can see is limited to the heightmap + surface kind (ground / water / foliage): it does not
 * recognise villages or player-built structures - those come in through location markers.
 */
public final class SceneAnalyzer {

    public static final int MAX_NATURAL_SCENES = 14;

    private SceneAnalyzer() {
    }

    private record Cand(SceneType type, int ix, int iz, double score) {
    }

    public static List<Scene> analyze(TerrainGrid g, Vec3d origin, List<SubjectInfo> players, List<Marker> markers) {
        List<Scene> out = new ArrayList<>();

        // ---- markers (always first-class)
        for (Marker m : markers) {
            if (!m.enabled()) {
                continue;
            }
            out.add(markerScene(g, m));
        }

        // ---- players
        List<SubjectInfo> usable = new ArrayList<>();
        for (SubjectInfo p : players) {
            if (p.role() != PlayerRole.NONE && p.role() != PlayerRole.IGNORE) {
                usable.add(p);
            }
        }
        for (SubjectInfo p : usable) {
            double w = switch (p.role()) {
                case FEATURED, SHOWCASE -> 90;
                case TRACK -> 80;
                case SECONDARY -> 60;
                default -> 55;
            };
            out.add(new Scene("player:" + p.uuid(), SceneType.PLAYER, p.pos(), 4.0, w, p.name(), null, p.uuid(),
                    Double.NaN));
        }
        if (usable.size() >= 2) {
            double cx = 0;
            double cy = 0;
            double cz = 0;
            for (SubjectInfo p : usable) {
                cx += p.pos().x();
                cy += p.pos().y();
                cz += p.pos().z();
            }
            Vec3d c = new Vec3d(cx / usable.size(), cy / usable.size(), cz / usable.size());
            double spread = 0;
            for (SubjectInfo p : usable) {
                spread = Math.max(spread, p.pos().distanceTo(c));
            }
            out.add(new Scene("group", SceneType.GROUP, c, Math.max(4.0, spread + 3.0), 75.0,
                    usable.size() + " players", null, null, Double.NaN));
        }

        // ---- terrain
        List<Cand> cands = new ArrayList<>();
        scanTerrain(g, cands);
        cands.sort(Comparator.comparingDouble(Cand::score).reversed());
        double minSep = Math.max(20.0, g.step() * 5.0);
        List<Cand> kept = new ArrayList<>();
        java.util.EnumMap<SceneType, Integer> perType = new java.util.EnumMap<>(SceneType.class);
        for (Cand c : cands) {
            if (perType.getOrDefault(c.type(), 0) >= maxPerType(c.type())) {
                continue; // keep the shortlist varied
            }
            boolean clash = false;
            for (Cand k : kept) {
                double dx = (c.ix() - k.ix()) * (double) g.step();
                double dz = (c.iz() - k.iz()) * (double) g.step();
                if (Math.sqrt(dx * dx + dz * dz) < minSep) {
                    clash = true;
                    break;
                }
            }
            if (!clash) {
                kept.add(c);
                perType.merge(c.type(), 1, Integer::sum);
                if (kept.size() >= MAX_NATURAL_SCENES) {
                    break;
                }
            }
        }
        int n = 0;
        for (Cand c : kept) {
            double x = g.worldX(c.ix());
            double z = g.worldZ(c.iz());
            double y = g.height(c.ix(), c.iz());
            Vec3d focus = new Vec3d(x, y, z);
            double near = 1.0 - Math.min(1.0, focus.distanceTo(origin) / (g.nx() * (double) g.step()));
            double interest = c.score() * (0.7 + 0.3 * near);
            out.add(new Scene("terrain:" + (n++), c.type(), focus, radiusFor(c.type()), interest,
                    c.type().label(), null, null, Double.NaN));
        }
        if (kept.isEmpty() && g.loadedColumns() > 0) {
            out.add(new Scene("terrain:open", SceneType.OPEN_LAND, new Vec3d(origin.x(), Math.max(origin.y(), 0), origin.z()),
                    10.0, 5.0, SceneType.OPEN_LAND.label(), null, null, Double.NaN));
        }
        out.sort(Comparator.comparingDouble(Scene::interest).reversed());
        return out;
    }

    private static int maxPerType(SceneType t) {
        return switch (t) {
            case PEAK -> 4;
            case CLIFF, VALLEY, WATER, FOREST -> 3;
            default -> 2;
        };
    }

    private static double radiusFor(SceneType t) {
        return switch (t) {
            case PEAK -> 14;
            case CLIFF -> 12;
            case VALLEY, WATER -> 22;
            case SHORE, FOREST -> 16;
            default -> 10;
        };
    }

    private static Scene markerScene(TerrainGrid g, Marker m) {
        Vec3d dir = Vec3d.fromRotation(m.yaw(), m.pitch());
        Vec3d hit = g == null ? null : g.raycast(m.pos(), dir, 120.0);
        Vec3d focus;
        if (hit != null && hit.distanceTo(m.pos()) >= 4.0) {
            focus = hit;
        } else {
            Vec3d flat = Vec3d.fromRotation(m.yaw(), 0.0);
            focus = m.pos().add(flat.scale(m.type() == MarkerType.FILM_HERE ? 12.0 : 26.0));
            double ground = g == null ? Double.NaN : g.groundAt(focus.x(), focus.z());
            if (!Double.isNaN(ground)) {
                focus = new Vec3d(focus.x(), Math.max(ground, m.pos().y() - 2.0), focus.z());
            }
        }
        double base = 100.0 + m.priority() * 25.0;
        return new Scene("marker:" + m.id(), SceneType.MARKER, focus, 14.0, base, m.name(), m.id(), null, m.yaw());
    }

    // ------------------------------------------------------------------ terrain features

    private static void scanTerrain(TerrainGrid g, List<Cand> out) {
        int nx = g.nx();
        int nz = g.nz();
        for (int iz = 2; iz < nz - 2; iz++) {
            for (int ix = 2; ix < nx - 2; ix++) {
                if (!g.loaded(ix, iz)) {
                    continue;
                }
                Surface s = g.surface(ix, iz);
                int h = g.height(ix, iz);

                // local window statistics (5x5)
                int water = 0;
                int foliage = 0;
                int count = 0;
                int maxDrop = 0;
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dx = -2; dx <= 2; dx++) {
                        if (!g.loaded(ix + dx, iz + dz)) {
                            continue;
                        }
                        count++;
                        Surface ns = g.surface(ix + dx, iz + dz);
                        if (ns == Surface.WATER) {
                            water++;
                        } else if (ns == Surface.FOLIAGE) {
                            foliage++;
                        }
                        if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && (dx != 0 || dz != 0)
                                && s == Surface.GROUND && ns == Surface.GROUND) {
                            // only bare ground counts: tree tops and water surfaces are not cliffs
                            maxDrop = Math.max(maxDrop, Math.abs(h - g.height(ix + dx, iz + dz)));
                        }
                    }
                }
                if (count < 20) {
                    continue; // too close to unknown territory to judge
                }
                double wf = water / (double) count;
                double ff = foliage / (double) count;

                if (s == Surface.WATER && wf >= 0.95) {
                    out.add(new Cand(SceneType.WATER, ix, iz, 28 + Math.min(10, g.nx() / 8.0)));
                } else if (wf >= 0.25 && wf <= 0.75) {
                    out.add(new Cand(SceneType.SHORE, ix, iz, 34));
                }
                if (ff >= 0.55 && s == Surface.FOLIAGE) {
                    out.add(new Cand(SceneType.FOREST, ix, iz, 26 + 10 * ff));
                }
                if (maxDrop >= 5 * Math.max(1, g.step() / 2) && s != Surface.WATER) {
                    out.add(new Cand(SceneType.CLIFF, ix, iz, 30 + Math.min(30, maxDrop * 2.0)));
                }

                // prominence relative to a ring ~6 cells away
                double ring = 0;
                int ringN = 0;
                for (int k = 0; k < 8; k++) {
                    double a = k * Math.PI / 4.0;
                    int rx = ix + (int) Math.round(Math.cos(a) * 6);
                    int rz = iz + (int) Math.round(Math.sin(a) * 6);
                    if (g.loaded(rx, rz)) {
                        ring += g.height(rx, rz);
                        ringN++;
                    }
                }
                if (ringN >= 5 && s != Surface.WATER) {
                    double prom = h - ring / ringN;
                    if (prom >= 8 && isLocalMax(g, ix, iz, 3)) {
                        out.add(new Cand(SceneType.PEAK, ix, iz, 40 + Math.min(40, prom * 1.5)));
                    } else if (-prom >= 8 && isLocalMin(g, ix, iz, 3)) {
                        out.add(new Cand(SceneType.VALLEY, ix, iz, 32 + Math.min(30, -prom)));
                    }
                }
            }
        }
    }

    private static boolean isLocalMax(TerrainGrid g, int ix, int iz, int r) {
        int h = g.height(ix, iz);
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                if (g.loaded(ix + dx, iz + dz) && g.height(ix + dx, iz + dz) > h) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isLocalMin(TerrainGrid g, int ix, int iz, int r) {
        int h = g.height(ix, iz);
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                if (g.loaded(ix + dx, iz + dz) && g.height(ix + dx, iz + dz) < h) {
                    return false;
                }
            }
        }
        return true;
    }
}
