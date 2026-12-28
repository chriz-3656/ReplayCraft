package org.replaycraft.model;

import java.util.ArrayList;
import java.util.List;

/** Per-player recorded positions and velocities, one entry per tick. */
public class PositionData {
    public List<Vec3> recordedPositions = new ArrayList<>();
    public List<Vec3> recordedVelocities = new ArrayList<>();
}
