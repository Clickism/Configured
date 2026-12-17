/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.event;

import de.clickism.configured.ConfigOption;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class ConfigEventBusTests {

    @Test
    public void testRegisterTriggerAndClear() {
        ConfigEventBus bus = new ConfigEventBus();
        ConfigOption<Integer> option = new ConfigOption<>("age", 18);
        ConfigOption<Integer> unregistered = new ConfigOption<>("other", 1);

        List<Integer> received = new ArrayList<>();
        bus.registerHandler(option, received::add, ConfigEventType.CHANGE);

        bus.trigger(option, 25, ConfigEventType.CHANGE);
        assertEquals(List.of(25), received);

        // Clearing handlers on an option with no handlers must not throw UnsupportedOperationException
        assertDoesNotThrow(() -> bus.clearHandlers(unregistered, ConfigEventType.CHANGE));

        bus.clearHandlers(option, ConfigEventType.CHANGE);
        bus.trigger(option, 30, ConfigEventType.CHANGE);
        assertEquals(List.of(25), received);
    }
}
