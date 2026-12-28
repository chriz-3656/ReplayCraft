package org.replaycraft.model;

/** Recorded chargeable item usage (bow, crossbow, trident, ...). */
public class ItemUseRecord {
    public int trackingTick;
    public String typeId;
    public int startTime;
    public int chargeTime;
    public int endTime;
    public int firedAt;
    public boolean isCharged;
}
