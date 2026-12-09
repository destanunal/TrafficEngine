package com.destan.trafficengine.data;

import com.destan.trafficengine.Constants;

/** Contiguous menu numbers without changing persistent road-block or brush IDs. */
public final class RoadPatternNumbers {
    public static final int NARROW_STRAIGHT_ID = 316;
    public static final int INWARD_SIDE_T_ID = 318;
    public static final int OUTWARD_SIDE_T_ID = 319;

    private static final int[] DISPLAY_ORDER = new int[Constants.MAX_ASPHALT_PATTERNS - 2];
    private static final int[] DISPLAY_NUMBERS = new int[Constants.MAX_ASPHALT_PATTERNS];

    static {
        int number = 0;
        for (int id = 0; id < Constants.MAX_ASPHALT_PATTERNS; id++) {
            if (!isVisible(id) || id == 315 || id == NARROW_STRAIGHT_ID || id == 317
                    || id == INWARD_SIDE_T_ID || id == OUTWARD_SIDE_T_ID) continue;
            DISPLAY_ORDER[number++] = id;
            switch (id) {
                case 1 -> DISPLAY_ORDER[number++] = NARROW_STRAIGHT_ID;
                case 23 -> {
                    DISPLAY_ORDER[number++] = INWARD_SIDE_T_ID;
                    DISPLAY_ORDER[number++] = OUTWARD_SIDE_T_ID;
                }
                case 246 -> DISPLAY_ORDER[number++] = 317;
                case 299 -> DISPLAY_ORDER[number++] = 315;
            }
        }
        for (int i = 0; i < DISPLAY_ORDER.length; i++) DISPLAY_NUMBERS[DISPLAY_ORDER[i]] = i;
    }

    private RoadPatternNumbers() {}

    public static boolean isVisible(int id) {
        return id >= 0 && id < Constants.MAX_ASPHALT_PATTERNS && id != 29 && id != 30;
    }

    /** Retired forms still load, but share a surviving form's caption and favorite. */
    public static int canonicalId(int id) {
        return id == 29 ? 11 : id == 30 ? 10 : id;
    }

    public static int displayNumber(int id) {
        id = canonicalId(id);
        return isVisible(id) ? DISPLAY_NUMBERS[id] : id;
    }

    public static int visibleCount() { return DISPLAY_ORDER.length; }
    public static int idAt(int displayNumber) { return DISPLAY_ORDER[displayNumber]; }
}
