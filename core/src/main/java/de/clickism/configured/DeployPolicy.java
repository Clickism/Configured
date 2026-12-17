/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

/**
 * Policies controlling how bundled classpath resources are deployed and updated
 * when configured via {@link Config#deployFrom(Class, String, DeployPolicy)}.
 */
public enum DeployPolicy {
    /**
     * Only deploys the resource if the target file does not exist yet.
     * Existing files on disk are never modified.
     */
    IF_MISSING,

    /**
     * Deploys the resource if missing, and merges new keys from the bundled resource
     * into the file on disk whenever the bundled resource changes, preserving user edits.
     */
    MERGE_ON_UPDATE,

    /**
     * Deploys the resource if missing, and overwrites the file on disk with the
     * bundled resource whenever the bundled resource changes.
     */
    REPLACE_ON_UPDATE,
}
