package org.replaycraft.model;

import org.powernukkitx.entity.Entity;

/** Persistent descriptor of a playback entity plus its transient live entity instance. */
public class PlaybackEntityData {
    public String typeId = "dbg:replayentity_steve";

    /** Runtime only: the spawned NPC entity used during playback. */
    public transient Entity customEntity;
}
