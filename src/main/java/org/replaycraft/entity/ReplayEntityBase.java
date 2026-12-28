package org.replaycraft.entity;

import org.powernukkitx.entity.EntityHuman;
import org.powernukkitx.entity.custom.CustomEntity;
import org.powernukkitx.level.format.IChunk;
import org.powernukkitx.nbt.tag.CompoundTag;

/**
 * Humanoid replay entity used to display recorded players. It extends {@link EntityHuman} so it
 * carries a skin, equipment slots and armour, while being registered as a custom entity whose
 * identifier is mapped by the bundled ReplayCraft resource pack.
 */
public abstract class ReplayEntityBase extends EntityHuman implements CustomEntity {
    protected ReplayEntityBase(IChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
        setPersistent(false);
    }

    /** Marks this entity as an internal ReplayCraft entity so recorders never capture it. */
    public boolean isReplayCraftEntity() {
        return true;
    }
}
