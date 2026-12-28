package org.replaycraft.model;

/** Persisted skin selection for a player (mirrors replayCraftSkinDB "skin,model,cape"). */
public class SkinRecord {
    public int skin;
    public int model;
    public int cape;

    public SkinRecord() {
    }

    public SkinRecord(int skin, int model, int cape) {
        this.skin = skin;
        this.model = model;
        this.cape = cape;
    }

    public String encode() {
        return skin + "," + model + "," + cape;
    }

    public static SkinRecord decode(String raw) {
        if (raw == null) {
            return new SkinRecord();
        }
        String[] parts = raw.split(",");
        SkinRecord rec = new SkinRecord();
        try {
            if (parts.length > 0) {
                rec.skin = Integer.parseInt(parts[0].trim());
            }
            if (parts.length > 1) {
                rec.model = Integer.parseInt(parts[1].trim());
            }
            if (parts.length > 2) {
                rec.cape = Integer.parseInt(parts[2].trim());
            }
        } catch (NumberFormatException ignored) {
            // Keep defaults on malformed records.
        }
        return rec;
    }
}
