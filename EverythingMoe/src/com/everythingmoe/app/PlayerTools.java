package com.everythingmoe.app;

import java.util.ArrayList;
import java.util.List;

/** Metadata and preference parsing for the video player's tool row. */
final class PlayerTools {

    private PlayerTools() {
    }

    static int icon(int id) {
        switch (id) {
            case VideoPlayerActivity.TOOL_NIGHT:
                return PlayerIcons.MOON;
            case VideoPlayerActivity.TOOL_CUSTOM:
                return PlayerIcons.PENCIL;
            case VideoPlayerActivity.TOOL_SHUFFLE:
                return PlayerIcons.SHUFFLE;
            case VideoPlayerActivity.TOOL_LOOP:
                return PlayerIcons.LOOP;
            case VideoPlayerActivity.TOOL_MUTE:
                return PlayerIcons.MUTE;
            case VideoPlayerActivity.TOOL_SLEEP:
                return PlayerIcons.TIMER;
            case VideoPlayerActivity.TOOL_AB:
                return PlayerIcons.AB;
            case VideoPlayerActivity.TOOL_EFFECT:
                return PlayerIcons.EQUALIZER;
            case VideoPlayerActivity.TOOL_SPEED:
                return PlayerIcons.SPEED;
            case VideoPlayerActivity.TOOL_SHOT:
                return PlayerIcons.CAMERA;
            case VideoPlayerActivity.TOOL_BACKGROUND:
                return PlayerIcons.BACKGROUND;
            case VideoPlayerActivity.TOOL_ROTATE:
                return PlayerIcons.ROTATE;
            case VideoPlayerActivity.TOOL_SUBTITLES:
                return PlayerIcons.SUBTITLE;
            default:
                return PlayerIcons.PIP;
        }
    }

    static String name(int id) {
        switch (id) {
            case VideoPlayerActivity.TOOL_NIGHT:
                return "Night mode";
            case VideoPlayerActivity.TOOL_CUSTOM:
                return "Customise";
            case VideoPlayerActivity.TOOL_SHUFFLE:
                return "Shuffle";
            case VideoPlayerActivity.TOOL_LOOP:
                return "Loop";
            case VideoPlayerActivity.TOOL_MUTE:
                return "Mute";
            case VideoPlayerActivity.TOOL_SLEEP:
                return "Sleep timer";
            case VideoPlayerActivity.TOOL_AB:
                return "A-B repeat";
            case VideoPlayerActivity.TOOL_EFFECT:
                return "Audio effect";
            case VideoPlayerActivity.TOOL_SPEED:
                return "Speed";
            case VideoPlayerActivity.TOOL_SHOT:
                return "Screenshot";
            case VideoPlayerActivity.TOOL_BACKGROUND:
                return "Background";
            case VideoPlayerActivity.TOOL_ROTATE:
                return "Rotate";
            case VideoPlayerActivity.TOOL_SUBTITLES:
                return "Subtitles";
            default:
                return "Pop-up";
        }
    }

    static List<Integer> parseHidden(String saved) {
        List<Integer> out = new ArrayList<Integer>();
        if (saved == null || saved.isEmpty()) {
            return out;
        }
        String[] parts = saved.split(",");
        for (int i = 0; i < parts.length; i++) {
            try {
                out.add(Integer.valueOf(Integer.parseInt(parts[i].trim())));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static String joinHidden(List<Integer> hidden) {
        StringBuilder list = new StringBuilder();
        for (int i = 0; i < hidden.size(); i++) {
            if (i > 0) {
                list.append(',');
            }
            list.append(hidden.get(i).intValue());
        }
        return list.toString();
    }
}
