package org.replaycraft.model;

import java.util.TreeMap;

/** Per-player recorded block placements keyed by recording tick. */
public class BlockStateData {
    public TreeMap<Integer, BlockChange> blockStateChanges = new TreeMap<>();
}
