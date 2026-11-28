package dev.reverie.core.project;

import java.nio.file.Path;

/** A project left open by a session that did not shut down cleanly, with a newer autosave available. */
public record RecoveryInfo(String folder, String name, Path autosaveFile, long autosaveTime, long projectTime) {
}
