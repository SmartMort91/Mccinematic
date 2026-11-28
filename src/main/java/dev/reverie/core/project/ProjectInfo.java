package dev.reverie.core.project;

/** Lightweight listing entry built from {@code project_metadata.json} + the folder on disk. */
public record ProjectInfo(String folder, String id, String name, long createdAt, long modifiedAt,
                          int pathCount, int playerCount, long sizeBytes, boolean recoverable) {
}
