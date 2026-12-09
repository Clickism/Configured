/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.event;

import de.clickism.configured.ConfigOption;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe event bus for configuration events.
 */
public class ConfigEventBus {

    private final Map<ConfigOption<?>, Map<ConfigEventType, List<ConfigEventHandler<?>>>> handlers =
            new ConcurrentHashMap<>();

    /**
     * Registers an event handler for a specific config option and event type.
     *
     * @param option  the config option
     * @param handler the event handler
     * @param type    the event type
     * @param <T>     the type of the config option
     */
    public <T> void registerHandler(ConfigOption<T> option, ConfigEventHandler<T> handler, ConfigEventType type) {
        handlers
                .computeIfAbsent(option, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(type, k -> new CopyOnWriteArrayList<>())
                .add(handler);
    }

    /**
     * Triggers all event handlers for a specific config option and event types.
     *
     * @param option the config option
     * @param value  the value associated with the event
     * @param types  the event types to trigger
     */
    public void trigger(ConfigOption<?> option, Object value, ConfigEventType... types) {
        for (var type : types) {
            triggerSingle(option, value, type);
        }
    }

    /**
     * Triggers event handlers for a specific config option and event type.
     */
    @SuppressWarnings("unchecked")
    private <T> void triggerSingle(ConfigOption<T> option, Object value, ConfigEventType type) {
        var byType = handlers.get(option);
        if (byType == null) return;
        var eventHandlers = byType.get(type);
        if (eventHandlers == null) return;
        for (var handler : eventHandlers) {
            var typedHandler = (ConfigEventHandler<T>) handler;
            typedHandler.handle((T) value);
        }
    }

    /**
     * Clears event handlers for a specific config option and event type.
     *
     * @param option the config option
     * @param type   the event type
     */
    public void clearHandlers(ConfigOption<?> option, ConfigEventType type) {
        var byType = handlers.get(option);
        if (byType != null) {
            byType.remove(type);
        }
    }

    /**
     * Clears all event handlers for a specific config option.
     *
     * @param option the config option
     */
    public void clearHandlers(ConfigOption<?> option) {
        handlers.remove(option);
    }

    /**
     * Clears all event handlers for all config options.
     */
    public void clearAllHandlers() {
        handlers.clear();
    }
}
