package org.replaycraft.model;

import org.powernukkitx.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Recorded ambient entity (mobs, projectiles, minecarts, ...) seen near a recorded player. */
public class AmbientEntityRec {
    public String typeId;
    /** Original runtime entity id (numeric string, key is "entity:" + id). */
    public String id;
    public TreeMap<Integer, AmbientTick> recordedData = new TreeMap<>();
    public int spawnTick;
    public Integer despawnTick;
    public int lastSeenTick;
    public boolean wasSpawned;
    public boolean isProjectile;
    public Vec3 velocity;
    public List<Object> entityComponents = new ArrayList<>();
    public TreeMap<Integer, Float> hurtTicks = new TreeMap<>();

    /** Runtime only: the live entity spawned for playback. */
    public transient Entity replayEntity;
    /** Runtime only: whether the live entity carries our recorder ownership tag. */
    public transient boolean owned;
}
