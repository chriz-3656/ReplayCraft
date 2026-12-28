package org.replaycraft.persistence;

import org.replaycraft.model.ActionData;
import org.replaycraft.model.AmbientEntityRec;
import org.replaycraft.model.BlockStateData;
import org.replaycraft.model.DamageRecord;
import org.replaycraft.model.EquipmentData;
import org.replaycraft.model.InteractionAfterData;
import org.replaycraft.model.InteractionBeforeData;
import org.replaycraft.model.ItemUseRecord;
import org.replaycraft.model.PlaybackEntityData;
import org.replaycraft.model.PositionData;
import org.replaycraft.model.RotationData;
import org.replaycraft.model.TrackedJoin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Persistent timelines for one recorded player inside a saved session. */
public class SavedPlayerData {
    public BlockStateData blockStateData = new BlockStateData();
    public PositionData positionData = new PositionData();
    public RotationData rotationData = new RotationData();
    public ActionData actionData = new ActionData();
    public InteractionAfterData interactionAfterData = new InteractionAfterData();
    public InteractionBeforeData interactionBeforeData = new InteractionBeforeData();
    public PlaybackEntityData playbackEntityData = new PlaybackEntityData();
    public EquipmentData equipmentData = new EquipmentData();
    public Map<String, AmbientEntityRec> ambientEntities = new LinkedHashMap<>();
    public TrackedJoin join = new TrackedJoin();
    public List<DamageRecord> damageEvents = new ArrayList<>();
    public List<ItemUseRecord> itemUseEvents = new ArrayList<>();
}
