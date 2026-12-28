package org.replaycraft.model;

import java.util.TreeMap;

/** State of blocks before a player interaction (broken/placed/toggled), keyed by tick. */
public class InteractionBeforeData {
    public TreeMap<Integer, BlockChange> blockStateBeforeInteractions = new TreeMap<>();
}
