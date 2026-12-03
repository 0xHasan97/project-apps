package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The reader's own order for the category grid. Favourite and History stay at
 * the top and never enter this list; every section behind them can be dragged.
 * The order is kept as the section ids alone, so a catalogue update can add a
 * category without rewriting anything the reader has already moved.
 */
final class HomeOrder {

    private static final String PREFS = "home_order";
    private static final String KEY = "sections";

    private HomeOrder() {
    }

    private static SharedPreferences store(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The sections in the saved order, with new ones appended in catalogue order. */
    static List<Catalog.Section> apply(Context context, List<Catalog.Section> sections) {
        List<Catalog.Section> ordered = new ArrayList<Catalog.Section>();
        Set<String> taken = new HashSet<String>();
        String saved = store(context).getString(KEY, "");
        if (saved != null && saved.length() > 0) {
            for (String id : saved.split("\n")) {
                if (id.length() == 0 || taken.contains(id)) {
                    continue;
                }
                for (Catalog.Section section : sections) {
                    if (section.id.equals(id)) {
                        ordered.add(section);
                        taken.add(id);
                        break;
                    }
                }
            }
        }
        for (Catalog.Section section : sections) {
            if (!taken.contains(section.id)) {
                ordered.add(section);
            }
        }
        return ordered;
    }

    /**
     * Exchanges two sections in the saved order. Every category keeps its own
     * place in the list, so dropping one card on another swaps the pair instead
     * of shifting a run of neighbours along. Hidden 18+ sections stay where
     * they are and are not disturbed by a swap between two visible categories.
     */
    static void swap(Context context, String firstId, String secondId) {
        if (firstId == null || secondId == null || firstId.equals(secondId)) {
            return;
        }
        List<Catalog.Section> all = apply(context, Catalog.allSections(context));
        int first = -1;
        int second = -1;
        for (int i = 0; i < all.size(); i++) {
            String id = all.get(i).id;
            if (id.equals(firstId)) {
                first = i;
            } else if (id.equals(secondId)) {
                second = i;
            }
        }
        if (first < 0 || second < 0) {
            return;
        }
        Catalog.Section held = all.get(first);
        all.set(first, all.get(second));
        all.set(second, held);
        StringBuilder out = new StringBuilder();
        for (Catalog.Section section : all) {
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(section.id);
        }
        store(context).edit().putString(KEY, out.toString()).apply();
    }
}
