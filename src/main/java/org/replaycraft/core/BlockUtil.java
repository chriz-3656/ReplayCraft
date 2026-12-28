package org.replaycraft.core;

import org.powernukkitx.block.Block;
import org.powernukkitx.block.property.type.BlockPropertyType;
import org.powernukkitx.level.Level;
import org.powernukkitx.math.Vector3;
import org.replaycraft.model.BlockChange;
import org.replaycraft.model.BlockPart;
import org.replaycraft.model.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts between PowerNukkitX blocks and recorded {@link BlockPart}/{@link BlockChange} data. */
public final class BlockUtil {
    private BlockUtil() {
    }

    /** Captures a single PNX block's position, id and block states. */
    public static BlockPart capturePart(Block block) {
        BlockPart part = new BlockPart();
        part.location = new Vec3(block.getFloorX(), block.getFloorY(), block.getFloorZ());
        part.typeId = block.getId();
        part.states = captureStates(block);
        return part;
    }

    public static BlockChange captureChange(Block block) {
        BlockPart part = capturePart(block);
        return BlockChange.single(part.location, part.typeId, part.states);
    }

    public static Map<String, Object> captureStates(Block block) {
        Map<String, Object> states = new LinkedHashMap<>();
        try {
            List<BlockPropertyType.BlockPropertyValue<?, ?, ?>> values = block.getPropertyValues();
            for (BlockPropertyType.BlockPropertyValue<?, ?, ?> value : values) {
                String name = value.getPropertyType().getName();
                Object serialized = value.getSerializedValue();
                if (serialized == null) {
                    Object raw = value.getValue();
                    if (raw instanceof Enum<?> e) {
                        serialized = e.name();
                    } else {
                        serialized = raw;
                    }
                }
                if (serialized instanceof Byte b) {
                    serialized = b.intValue();
                } else if (serialized instanceof Short s) {
                    serialized = s.intValue();
                }
                states.put(name, serialized);
            }
        } catch (Throwable ignored) {
            // Property capture is best-effort; default states are still applied on playback.
        }
        return states;
    }

    /** Applies a recorded single block or multi-part structure to the world. */
    public static void applyChange(Level level, BlockChange change) {
        if (level == null || change == null) {
            return;
        }
        if (change.isBed()) {
            applyPart(level, change.lowerPart);
            applyPart(level, change.upperPart);
        } else if (change.isTwoPart()) {
            applyPart(level, change.thisPart);
            applyPart(level, change.otherPart);
        } else if (change.isSingle()) {
            applyPart(level, change.primaryPart());
        }
    }

    public static void applyPart(Level level, BlockPart part) {
        if (level == null || part == null || part.location == null || part.typeId == null) {
            return;
        }
        try {
            Block block = Block.get(part.typeId);
            if (block == null) {
                return;
            }
            block = block.clone();
            applyStates(block, part.states);
            level.setBlock(new Vector3(part.x(), part.y(), part.z()), block);
        } catch (Throwable ignored) {
            // Unknown block ids or version-specific state mismatches are skipped silently.
        }
    }

    /** Reads a boolean-like block property under any of the given candidate names. */
    public static boolean boolState(Block block, String... names) {
        if (block == null) {
            return false;
        }
        for (String name : names) {
            try {
                Object value = block.getPropertyValue(name);
                if (value instanceof Boolean b) {
                    return b;
                }
                if (value instanceof Number n) {
                    return n.intValue() != 0;
                }
                if (value instanceof String s) {
                    if (s.equalsIgnoreCase("true")) return true;
                    if (s.equalsIgnoreCase("false")) return false;
                    try {
                        return Integer.parseInt(s) != 0;
                    } catch (NumberFormatException ignored) {
                        // fall through to next name
                    }
                }
            } catch (Throwable ignored) {
                // Try the next candidate name.
            }
        }
        return false;
    }

    /** Reads an integer block property (usually a direction) under any of the given candidate names. */
    public static int intState(Block block, int fallback, String... names) {
        if (block == null) {
            return fallback;
        }
        for (String name : names) {
            try {
                Object value = block.getPropertyValue(name);
                if (value instanceof Number n) {
                    return n.intValue();
                }
                if (value instanceof String s) {
                    try {
                        return Integer.parseInt(s.trim());
                    } catch (NumberFormatException ignored) {
                        // fall through
                    }
                }
            } catch (Throwable ignored) {
                // Try the next candidate name.
            }
        }
        return fallback;
    }

    /** Records the other half of a bed relative to the broken part. */
    private static Vec3 otherBedPos(Block block) {
        boolean isHead = boolState(block, "head_piece_bit", "is_head_piece");
        int direction = intState(block, 0, "direction", "minecraft:cardinal_direction");
        int x = block.getFloorX();
        int y = block.getFloorY();
        int z = block.getFloorZ();
        if (isHead) {
            switch (direction) {
                case 2: z += 1; break; // north
                case 0: z -= 1; break; // south
                case 3: x -= 1; break; // west
                case 1: x += 1; break; // east
                default: break;
            }
        } else {
            switch (direction) {
                case 2: z -= 1; break;
                case 0: z += 1; break;
                case 3: x += 1; break;
                case 1: x -= 1; break;
                default: break;
            }
        }
        return new Vec3(x, y, z);
    }

    /** Before-record for a bed or door interaction: captures both halves into lowerPart/upperPart. */
    public static BlockChange captureTwoPartBefore(Block block, boolean isBed) {
        Level level = block.getLevel();
        BlockPart thisPart = capturePart(block);
        if (isBed) {
            Vec3 otherPos = otherBedPos(block);
            Block otherBlock = level.getBlock((int) otherPos.x, (int) otherPos.y, (int) otherPos.z);
            BlockPart otherPart = capturePart(otherBlock);
            return BlockChange.bed(otherPart, thisPart);
        }
        boolean isUpper = boolState(block, "upper_block_bit", "is_upper_block");
        if (isUpper) {
            return null;
        }
        Block upperBlock = level.getBlock(block.getFloorX(), block.getFloorY() + 1, block.getFloorZ());
        BlockPart upperPart = capturePart(upperBlock);
        return BlockChange.twoPart(thisPart, upperPart);
    }

    /** After-record for a broken bed: stores both parts as thisPart/otherPart in the block state map. */
    public static BlockChange captureBedBroken(Block block) {
        Level level = block.getLevel();
        Vec3 otherPos = otherBedPos(block);
        Block otherBlock = level.getBlock((int) otherPos.x, (int) otherPos.y, (int) otherPos.z);
        BlockPart thisPart = capturePart(block);
        BlockPart otherPart = capturePart(otherBlock);
        BlockChange change = BlockChange.twoPart(thisPart, otherPart);
        change.location = thisPart.location;
        change.typeId = thisPart.typeId;
        change.states = new LinkedHashMap<>(thisPart.states);
        return change;
    }

    /** After-record for a door placement/break: captures lowerPart/upperPart from whichever half was touched. */
    public static BlockChange captureDoorAfter(Block block) {
        Level level = block.getLevel();
        boolean isUpper = boolState(block, "upper_block_bit", "is_upper_block");
        if (isUpper) {
            return null;
        }
        BlockPart lowerPart = capturePart(block);
        Block upperBlock = level.getBlock(block.getFloorX(), block.getFloorY() + 1, block.getFloorZ());
        BlockPart upperPart = capturePart(upperBlock);
        BlockChange change = BlockChange.bed(lowerPart, upperPart);
        change.location = lowerPart.location;
        change.typeId = lowerPart.typeId;
        change.states = new LinkedHashMap<>(lowerPart.states);
        return change;
    }

    /** After-record for interacting with either half of a door (toggle open/close). */
    public static BlockChange captureDoorInteract(Block block) {
        Level level = block.getLevel();
        boolean isUpper = boolState(block, "upper_block_bit", "is_upper_block");
        int lowerY = isUpper ? block.getFloorY() - 1 : block.getFloorY();
        int upperY = lowerY + 1;
        Block lowerBlock = level.getBlock(block.getFloorX(), lowerY, block.getFloorZ());
        Block upperBlock = level.getBlock(block.getFloorX(), upperY, block.getFloorZ());
        return BlockChange.bed(capturePart(lowerBlock), capturePart(upperBlock));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void applyStates(Block block, Map<String, Object> states) {
        if (states == null || states.isEmpty()) {
            return;
        }
        List<BlockPropertyType.BlockPropertyValue<?, ?, ?>> currentValues = block.getPropertyValues();
        if (currentValues == null) {
            return;
        }
        for (BlockPropertyType.BlockPropertyValue<?, ?, ?> current : currentValues) {
            BlockPropertyType property = current.getPropertyType();
            String name = property.getName();
            if (!states.containsKey(name)) {
                continue;
            }
            Object raw = states.get(name);
            Object normalized = normalizeValue(property, raw);
            if (normalized == null) {
                continue;
            }
            try {
                BlockPropertyType.BlockPropertyValue created = property.tryCreateValue(normalized);
                if (created != null) {
                    block.setPropertyValue(created);
                }
            } catch (Throwable ignored) {
                // Ignore states this server version does not accept.
            }
        }
    }

    @SuppressWarnings("rawtypes")
    private static Object normalizeValue(BlockPropertyType property, Object raw) {
        if (raw == null) {
            return null;
        }
        Object defaultValue = null;
        try {
            defaultValue = property.getDefaultValue();
        } catch (Throwable ignored) {
            // Some property types may not expose a default value.
        }
        if (raw instanceof Double d) {
            if (defaultValue instanceof Integer || defaultValue instanceof Byte || defaultValue instanceof Short
                    || defaultValue instanceof Long || defaultValue instanceof Float) {
                return d.intValue();
            }
            if (defaultValue instanceof Boolean) {
                return d != 0;
            }
            if (defaultValue instanceof String) {
                return String.valueOf(d.intValue());
            }
        }
        if (raw instanceof Number n && (defaultValue instanceof Boolean)) {
            return n.intValue() != 0;
        }
        return raw;
    }
}
