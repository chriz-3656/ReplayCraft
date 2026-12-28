package org.replaycraft.model;

/** Records the tick at which a tracked player joined the recording and their display name. */
public class TrackedJoin {
    public int joinTick;
    public String name;

    public TrackedJoin() {
    }

    public TrackedJoin(int joinTick, String name) {
        this.joinTick = joinTick;
        this.name = name;
    }
}
