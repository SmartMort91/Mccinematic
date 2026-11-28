package dev.reverie.core.project;

/** A player chosen for a project, stored by UUID so the choice survives name changes and relogs. */
public record PlayerSelection(String uuid, String name, PlayerRole role) {
}
