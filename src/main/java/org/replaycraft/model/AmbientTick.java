package org.replaycraft.model;

/** Per-tick snapshot of a recorded ambient (non-player) entity. */
public class AmbientTick {
    public Vec3 location = new Vec3();
    public Vec2 rotation = new Vec2();
    public String mountType;
    public String riderType;
    public Integer mountIndex;
    public Integer riderIndex;
}
