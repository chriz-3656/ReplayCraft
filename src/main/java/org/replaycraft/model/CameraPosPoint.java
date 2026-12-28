package org.replaycraft.model;

/** A recorded camera waypoint position with its tick on the replay timeline. */
public class CameraPosPoint {
    public Vec3 position = new Vec3();
    public int tick;
    public boolean instant;
}
