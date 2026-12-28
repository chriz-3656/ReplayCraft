package org.replaycraft.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** A single recorded block permutation: world location + type id + block states. */
public class BlockPart {
    public Vec3 location = new Vec3();
    public String typeId;
    public Map<String, Object> states = new LinkedHashMap<>();

    public BlockPart() {
    }

    public BlockPart(Vec3 location, String typeId, Map<String, Object> states) {
        this.location = location == null ? new Vec3() : location;
        this.typeId = typeId;
        if (states != null) {
            this.states = new LinkedHashMap<>(states);
        }
    }

    public int x() {
        return (int) Math.floor(location.x);
    }

    public int y() {
        return (int) Math.floor(location.y);
    }

    public int z() {
        return (int) Math.floor(location.z);
    }
}
