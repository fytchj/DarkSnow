package io.fytchj.darksnow.core.gui;

import java.util.List;

/**
 * Clickable GUI slot with actions executed on click.
 */
public record GuiSlot(int slot, GuiItem item, List<String> actions) {

    public GuiSlot {
        actions = List.copyOf(actions);
    }
}
