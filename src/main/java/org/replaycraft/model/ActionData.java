package org.replaycraft.model;

import java.util.ArrayList;
import java.util.List;

/** Per-player recorded per-tick action flags (0/1 arrays plus mounted entity type id). */
public class ActionData {
    public List<Integer> isSneaking = new ArrayList<>();
    public List<Integer> isSwimming = new ArrayList<>();
    public List<Integer> isClimbing = new ArrayList<>();
    public List<Integer> isFalling = new ArrayList<>();
    public List<Integer> isFlying = new ArrayList<>();
    public List<Integer> isGliding = new ArrayList<>();
    public List<Integer> isRiding = new ArrayList<>();
    public List<Integer> isSprinting = new ArrayList<>();
    public List<Integer> isSleeping = new ArrayList<>();
    public List<String> ridingTypeId = new ArrayList<>();
    public List<Integer> isCrawling = new ArrayList<>();

    public static int at(List<Integer> list, int index) {
        if (list == null || index < 0 || index >= list.size()) {
            return 0;
        }
        Integer value = list.get(index);
        return value == null ? 0 : value;
    }

    public static String atStr(List<String> list, int index) {
        if (list == null || index < 0 || index >= list.size()) {
            return null;
        }
        return list.get(index);
    }
}
