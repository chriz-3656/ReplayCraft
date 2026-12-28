package org.replaycraft.model;

import java.util.ArrayList;
import java.util.List;

/** Per-player recorded rotations, one entry per tick. */
public class RotationData {
    public List<Vec2> recordedRotations = new ArrayList<>();
}
