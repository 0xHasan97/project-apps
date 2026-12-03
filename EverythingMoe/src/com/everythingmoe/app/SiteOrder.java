package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The order the reader gives the sites inside one section. It is kept apart from
 * the catalogue, so the bundled file stays as it was and a site added by a later
 * build is appended after the ones already placed.
 */
final class SiteOrder {

private static final String PREFS = "site_order";

private SiteOrder() {
}

private static SharedPreferences store(Context context) {
return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
}

private static String key(String sectionId) {
return "section_" + (sectionId == null ? "" : sectionId);
}

/** The saved order first, then every site the catalogue has not seen here yet. */
static synchronized List<Catalog.Site> apply(Context context, String sectionId,
List<Catalog.Site> sites) {
List<Catalog.Site> out = new ArrayList<Catalog.Site>();
if (sites == null) {
return out;
}
List<String> saved = read(store(context).getString(key(sectionId), ""));
Set<String> used = new LinkedHashSet<String>();
for (String url : saved) {
String wanted = Collections.key(url);
if (wanted.length() == 0 || used.contains(wanted)) {
continue;
}
for (Catalog.Site site : sites) {
if (Collections.key(site.url).equals(wanted)) {
used.add(wanted);
out.add(site);
break;
}
}
}
for (Catalog.Site site : sites) {
String siteKey = Collections.key(site.url);
if (siteKey.length() > 0 && !used.contains(siteKey)) {
used.add(siteKey);
out.add(site);
}
}
return out;
}

/**
 * Exchanges two sites in the section's own order. The whole section is written,
 * hidden rows included, so an 18+ site keeps its place while the switch is off.
 */
static synchronized void swap(Context context, String sectionId,
List<Catalog.Site> fullSites, String firstUrl, String secondUrl) {
if (fullSites == null || fullSites.size() < 2) {
return;
}
String first = Collections.key(firstUrl);
String second = Collections.key(secondUrl);
if (first.length() == 0 || second.length() == 0 || first.equals(second)) {
return;
}
List<Catalog.Site> ordered = apply(context, sectionId, fullSites);
int from = -1;
int to = -1;
for (int i = 0; i < ordered.size(); i++) {
String siteKey = Collections.key(ordered.get(i).url);
if (siteKey.equals(first)) {
from = i;
} else if (siteKey.equals(second)) {
to = i;
}
}
if (from < 0 || to < 0) {
return;
}
Catalog.Site moved = ordered.get(from);
ordered.set(from, ordered.get(to));
ordered.set(to, moved);
List<String> urls = new ArrayList<String>();
for (Catalog.Site site : ordered) {
urls.add(site.url);
}
write(context, key(sectionId), urls);
}

private static List<String> read(String raw) {
List<String> list = new ArrayList<String>();
if (raw == null || raw.length() == 0) {
return list;
}
for (String line : raw.split("\n")) {
String value = line.trim();
if (value.length() > 0) {
list.add(value);
}
}
return list;
}

private static void write(Context context, String name, List<String> urls) {
StringBuilder raw = new StringBuilder();
for (String url : urls) {
if (url == null || url.length() == 0) {
continue;
}
if (raw.length() > 0) {
raw.append("\n");
}
raw.append(url);
}
store(context).edit().putString(name, raw.toString()).apply();
}
}
