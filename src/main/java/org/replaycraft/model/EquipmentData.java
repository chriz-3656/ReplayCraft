package org.replaycraft.model;

import java.util.ArrayList;
import java.util.List;

/** Per-player recorded equipment timelines. Entries are only appended when the held/worn item changes. */
public class EquipmentData {
    public List<EquipEntry> weapon1 = new ArrayList<>();
    public List<EquipEntry> weapon2 = new ArrayList<>();
    public List<EquipEntry> armor1 = new ArrayList<>();
    public List<EquipEntry> armor2 = new ArrayList<>();
    public List<EquipEntry> armor3 = new ArrayList<>();
    public List<EquipEntry> armor4 = new ArrayList<>();

    /** Returns the most recent item recorded at or before {@code tick}, or "air". */
    public static String itemAt(List<EquipEntry> entries, int tick) {
        if (entries == null || entries.isEmpty()) {
            return "air";
        }
        int low = 0;
        int high = entries.size() - 1;
        String result = "air";
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (entries.get(mid).tick <= tick) {
                result = entries.get(mid).item;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }
        return result == null ? "air" : result;
    }
}
