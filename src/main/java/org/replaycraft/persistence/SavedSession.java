package org.replaycraft.persistence;

import org.replaycraft.model.ReplaySession;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A persisted recording (the session settings plus per-player timelines) keyed by buildName. */
public class SavedSession {
    /** Session settings with transient map fields omitted by Gson. */
    public ReplaySession settings = new ReplaySession();
    public List<String> allRecordedPlayerIds = new ArrayList<>();
    public Map<String, SavedPlayerData> players = new LinkedHashMap<>();
}
