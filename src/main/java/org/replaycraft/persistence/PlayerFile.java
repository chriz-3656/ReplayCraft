package org.replaycraft.persistence;

import org.replaycraft.model.PlayerSettings;
import org.replaycraft.model.SkinRecord;

import java.util.LinkedHashMap;
import java.util.Map;

/** On-disk record for one player: preferences, skin selection and saved builds. */
public class PlayerFile {
    public PlayerSettings settings = new PlayerSettings();
    public SkinRecord skin = new SkinRecord();
    public Map<String, SavedSession> sessions = new LinkedHashMap<>();
}
