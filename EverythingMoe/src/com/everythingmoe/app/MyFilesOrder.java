package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The order of the boxes on the My Files home screen. A long press picks one box,
 * a long press on another box swaps their places, and the order is kept on disk.
 */
final class MyFilesOrder {

    private static final String PREFS = "myfiles_order";
    private static final String KEY = "tiles";
    /** Left to right, top to bottom, the order a fresh install shows. */
    static final String[] IDS = {
            "photos", "videos", "audio", "docs", "apks", "archives", "apps"
    };

    private MyFilesOrder() {
    }

    private static SharedPreferences store(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The saved order, with any new box appended at the end. */
    static List<String> order(Context context) {
        List<String> result = new ArrayList<String>();
        String saved = store(context).getString(KEY, "");
        if (saved != null && saved.length() > 0) {
            for (String id : saved.split("\n")) {
                if (id.length() == 0 || result.contains(id) || !known(id)) {
                    continue;
                }
                result.add(id);
            }
        }
        for (String id : IDS) {
            if (!result.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    private static boolean known(String id) {
        for (String one : IDS) {
            if (one.equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Exchanges two boxes in the saved order. */
    static void swap(Context context, String first, String second) {
        if (first == null || second == null || first.equals(second)) {
            return;
        }
        List<String> all = order(context);
        int a = all.indexOf(first);
        int b = all.indexOf(second);
        if (a < 0 || b < 0) {
            return;
        }
        all.set(a, second);
        all.set(b, first);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            if (i > 0) {
                out.append('\n');
            }
            out.append(all.get(i));
        }
        store(context).edit().putString(KEY, out.toString()).apply();
    }
}
