package org.replaycraft.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A recorded block modification. A single block stores {@link #location}/{@link #typeId}/{@link #states};
 * multi-part blocks (beds and two-tall blocks such as doors) store {@link #lowerPart}/{@link #upperPart}
 * or {@link #thisPart}/{@link #otherPart} instead, mirroring the original add-on's recorded JSON shape.
 */
public class BlockChange {
    public Vec3 location;
    public String typeId;
    public Map<String, Object> states;
    public BlockPart lowerPart;
    public BlockPart upperPart;
    public BlockPart thisPart;
    public BlockPart otherPart;
    /** Optional metadata ("break" for broken blocks, item id for interactions). */
    public String eventType;
    public String itemId;

    public BlockChange() {
    }

    public static BlockChange single(Vec3 location, String typeId, Map<String, Object> states) {
        BlockChange change = new BlockChange();
        change.location = location;
        change.typeId = typeId;
        change.states = states == null ? new LinkedHashMap<>() : new LinkedHashMap<>(states);
        return change;
    }

    public static BlockChange bed(BlockPart lower, BlockPart upper) {
        BlockChange change = new BlockChange();
        change.lowerPart = lower;
        change.upperPart = upper;
        return change;
    }

    public static BlockChange twoPart(BlockPart thisPart, BlockPart otherPart) {
        BlockChange change = new BlockChange();
        change.thisPart = thisPart;
        change.otherPart = otherPart;
        return change;
    }

    public boolean isBed() {
        return lowerPart != null && upperPart != null;
    }

    public boolean isTwoPart() {
        return thisPart != null && otherPart != null;
    }

    public boolean isSingle() {
        return !isBed() && !isTwoPart() && location != null && typeId != null;
    }

    /** Returns the primary single block entry, or the first part of a multi-part entry. */
    public BlockPart primaryPart() {
        if (isBed()) {
            return lowerPart;
        }
        if (isTwoPart()) {
            return thisPart;
        }
        return new BlockPart(location, typeId, states);
    }

    public List<BlockPart> parts() {
        List<BlockPart> list = new ArrayList<>(2);
        if (isBed()) {
            list.add(lowerPart);
            list.add(upperPart);
        } else if (isTwoPart()) {
            list.add(thisPart);
            list.add(otherPart);
        } else if (location != null && typeId != null) {
            list.add(new BlockPart(location, typeId, states));
        }
        return list;
    }
}
