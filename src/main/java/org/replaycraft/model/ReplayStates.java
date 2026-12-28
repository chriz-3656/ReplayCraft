package org.replaycraft.model;

/** Session states used by the replay state machine (identical names to the original add-on). */
public final class ReplayStates {
    public static final String DEFAULT = "default";
    public static final String REC_PENDING = "recPending";
    public static final String REC_PAUSED = "recPaused";
    public static final String REC_SAVED = "recSaved";
    public static final String REC_START_REP = "recStartRep";
    public static final String VIEW_START_REP = "viewStartRep";
    public static final String REC_COMPLETED = "recCompleted";
    public static final String REC_CAM_SETUP = "recCamSetup";
    public static final String EDITING_CAMERA_POS = "editingCameraPos";

    private ReplayStates() {
    }
}
