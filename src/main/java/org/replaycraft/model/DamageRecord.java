package org.replaycraft.model;

/** Recorded damage event between two entities during a recording. */
public class DamageRecord {
    public String playerID;
    public String playerName;
    public String attackerTypeId;
    public int hurtTick;
    public float DamageDealt;
    public String Weapon = "unknown";
    public String VictimID;
    public String VictimName;
    public String victimTypeId;
}
