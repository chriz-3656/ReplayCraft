package org.replaycraft.model;

/** An equipment change: at {@code tick} the entity started holding/wearing {@code item} (type id or "air"). */
public class EquipEntry {
    public int tick;
    public String item;

    public EquipEntry() {
    }

    public EquipEntry(int tick, String item) {
        this.tick = tick;
        this.item = item;
    }
}
