package org.replaycraft.model;

import java.util.TreeMap;

/** State of blocks after a player interaction (placed/door/interaction result), keyed by tick. */
public class InteractionAfterData {
    /** Field name intentionally keeps the original add-on's spelling for storage parity. */
    public TreeMap<Integer, BlockChange> blockSateAfterInteractions = new TreeMap<>();
}
