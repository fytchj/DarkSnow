package io.fytchj.darksnow.core.gui;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loaded GUI definition from {@code guis/*.yml}.
 */
public record GuiDefinition(
        String id,
        String title,
        int rows,
        GuiItem fill,
        Map<Integer, GuiSlot> slots
) {

    public GuiDefinition {
        slots = Collections.unmodifiableMap(new LinkedHashMap<>(slots));
    }

    public int size() {
        return rows * 9;
    }
}
