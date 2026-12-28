package org.replaycraft.model;

/** Playback HUD configuration (action bar / title element). */
public class PlaybackHud {
    public boolean isVisible = false;
    public boolean compactMode = true;
    /** 0 = action bar, 1 = title. */
    public int elementToUse = 0;
}
