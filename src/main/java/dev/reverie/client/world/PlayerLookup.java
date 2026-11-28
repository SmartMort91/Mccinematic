package dev.reverie.client.world;

import dev.reverie.core.snapshot.PlayerSnapshot;
import dev.reverie.core.util.Vec3d;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads players from the client world on the game thread and converts them to immutable snapshots. These are
 * the players currently loaded around the camera; offline or far-away players are not available to the client.
 *
 * <p>ASSUMED (stable Mojang-name API, not individually verified for 26.2): {@code ClientLevel#players()},
 * {@code Entity#getUUID()}, {@code Entity#getName()}, {@code Entity#getX/Y/Z()}, {@code getYRot/getXRot}.
 */
public final class PlayerLookup {

    private PlayerLookup() {
    }

    public static List<PlayerSnapshot> loadedPlayers(Minecraft mc) {
        List<PlayerSnapshot> out = new ArrayList<>();
        if (mc.level == null) {
            return out;
        }
        for (Player p : mc.level.players()) {
            out.add(snapshot(p));
        }
        out.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return out;
    }

    /** Feet position of a loaded player, or null if they are not currently loaded. */
    public static Vec3d positionOf(Minecraft mc, String uuid) {
        if (mc.level == null || uuid == null) {
            return null;
        }
        for (Player p : mc.level.players()) {
            if (p.getUUID().toString().equals(uuid)) {
                return new Vec3d(p.getX(), p.getY(), p.getZ());
            }
        }
        return null;
    }

    public static PlayerSnapshot find(Minecraft mc, String uuid) {
        if (mc.level == null || uuid == null) {
            return null;
        }
        for (Player p : mc.level.players()) {
            if (p.getUUID().toString().equals(uuid)) {
                return snapshot(p);
            }
        }
        return null;
    }

    private static PlayerSnapshot snapshot(Player p) {
        return new PlayerSnapshot(p.getUUID().toString(), p.getName().getString(),
                new Vec3d(p.getX(), p.getY(), p.getZ()), p.getYRot(), p.getXRot());
    }
}
