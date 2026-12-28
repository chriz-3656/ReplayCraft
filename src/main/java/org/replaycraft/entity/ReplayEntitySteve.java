package org.replaycraft.entity;

import org.powernukkitx.entity.custom.CustomEntityDefinition;
import org.powernukkitx.level.format.IChunk;
import org.powernukkitx.nbt.tag.CompoundTag;

/** Classic (Steve) replay entity. */
public class ReplayEntitySteve extends ReplayEntityBase {
    public static final String IDENTIFIER = "dbg:replayentity_steve";

    public static final CustomEntityDefinition DEF = CustomEntityDefinition.simpleBuilder(IDENTIFIER)
            .isSummonable(true)
            .hasSpawnEgg(false)
            .isPersistent(false)
            .originalName("Replay Entity")
            .collisionBox(0.6f, 1.8f)
            .health(20)
            .build();

    public ReplayEntitySteve(IChunk chunk, CompoundTag nbt) {
        super(chunk, nbt);
    }

    @Override
    public String getIdentifier() {
        return IDENTIFIER;
    }
}
