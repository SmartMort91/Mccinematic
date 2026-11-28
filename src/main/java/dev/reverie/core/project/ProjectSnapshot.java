package dev.reverie.core.project;

/**
 * Fully serialised project state, safe to hand to a worker thread (strings only). Taken on the game thread
 * so the worker never reads a project that is being mutated.
 */
public record ProjectSnapshot(String folder, String id, String name, String projectJson, String metadataJson) {
}
