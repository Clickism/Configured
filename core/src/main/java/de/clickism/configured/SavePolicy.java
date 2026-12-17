/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

/**
 * Policies for saving configuration files.
 */
public enum SavePolicy {
    /**
     * Omits unregistered keys when saving.
     * By default, unregistered keys present in the file are preserved to avoid data loss.
     */
    IGNORE_UNREGISTERED,
    /**
     * Writes hidden config options even when they still have their default value.
     */
    SAVE_HIDDEN,
}
