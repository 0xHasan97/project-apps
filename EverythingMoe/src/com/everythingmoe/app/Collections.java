package com.everythingmoe.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The two collections that point at sites instead of holding them. A favourite or a
 * visit is kept as the address and the name only: the record itself stays in the
 * catalogue, in its own section, and these never move or change it.
 */
final class Collections {

/** A site as a collection remembers it: the address is the whole identity. */
static final class Ref {
final String url;
final String name;
final long time;

Ref(String url, String name, long time) {
this.url = url == null ? "" : url;
this.name = name == null ? "" : name;
this.time = time;
}
}

private static final String PREFS = "collections";
private static final String FAVOURITES = "favourites";
private static final String HISTORY = "history";
static final int HISTORY_LIMIT = 200;

private Collections() {
}

private static SharedPreferences store(Context context) {
return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
}

// --------------------------------------------------------------- favourites

/** Newest first: the last site pinned is the first card in the collection. */
static synchronized List<Ref> favourites(Context context) {
return read(store(context).getString(FAVOURITES, "[]"));
}

static synchronized boolean isFavourite(Context context, String url) {
String key = key(url);
if (key.length() == 0) {
return false;
}
for (Ref ref : favourites(context)) {
if (key(ref.url).equals(key)) {
return true;
}
}
return false;
}

/** Pins the site, or unpins it. Returns what it is now: true when it is pinned. */
static synchronized boolean toggleFavourite(Context context, String url, String name) {
String key = key(url);
if (key.length() == 0) {
return false;
}
List<Ref> list = favourites(context);
for (int i = 0; i < list.size(); i++) {
if (key(list.get(i).url).equals(key)) {
list.remove(i);
write(context, FAVOURITES, list);
return false;
}
}
list.add(0, new Ref(url, name, System.currentTimeMillis()));
write(context, FAVOURITES, list);
return true;
}

/** Unpins the site. Its section and its visits are left exactly as they were. */
static synchronized void removeFavourite(Context context, String url) {
String key = key(url);
List<Ref> list = favourites(context);
for (int i = 0; i < list.size(); i++) {
if (key(list.get(i).url).equals(key)) {
list.remove(i);
write(context, FAVOURITES, list);
return;
}
}
}

/**
 * Exchanges two cards in the collection. A pin still puts a new site at the top,
 * so the reader's move lasts until the collection itself changes.
 */
static synchronized void swapFavourite(Context context, String firstUrl,
String secondUrl) {
swap(context, FAVOURITES, firstUrl, secondUrl);
}
// ------------------------------------------------------------------ history

/** Most recently visited first. One entry per address, stamped by its last visit. */
static synchronized List<Ref> history(Context context) {
return read(store(context).getString(HISTORY, "[]"));
}

static synchronized long lastVisit(Context context, String url) {
String key = key(url);
if (key.length() == 0) {
return 0L;
}
for (Ref ref : history(context)) {
if (key(ref.url).equals(key)) {
return ref.time;
}
}
return 0L;
}

/**
 * A visit: the site moves to the top with a new stamp instead of appearing twice,
 * and nothing about its own record or its section is touched.
 */
static synchronized void visit(Context context, String url, String name) {
String key = key(url);
if (key.length() == 0) {
return;
}
List<Ref> list = history(context);
for (int i = 0; i < list.size(); i++) {
if (key(list.get(i).url).equals(key)) {
list.remove(i);
break;
}
}
list.add(0, new Ref(url, name, System.currentTimeMillis()));
while (list.size() > HISTORY_LIMIT) {
list.remove(list.size() - 1);
}
write(context, HISTORY, list);
}

/** Exchanges two cards in the visited list until a visit adds one at the top. */
static synchronized void swapHistory(Context context, String firstUrl,
String secondUrl) {
swap(context, HISTORY, firstUrl, secondUrl);
}
/** Forgets every visit. Favourites, sections and the sites themselves stay. */
static synchronized void clearHistory(Context context) {
write(context, HISTORY, new ArrayList<Ref>());
}

// --------------------------------------------------------------------- keys

/**
 * The address without its scheme, www, trailing slash or fragment, so the same site
 * reached by two spellings is still one entry.
 */
static String key(String url) {
if (url == null) {
return "";
}
String value = url.trim().toLowerCase(Locale.US);
int hash = value.indexOf('#');
if (hash >= 0) {
value = value.substring(0, hash);
}
while (value.endsWith("/") && value.length() > 1) {
value = value.substring(0, value.length() - 1);
}
return value;
}

private static void swap(Context context, String name, String firstUrl,
String secondUrl) {
String first = key(firstUrl);
String second = key(secondUrl);
if (first.length() == 0 || second.length() == 0 || first.equals(second)) {
return;
}
List<Ref> list = read(store(context).getString(name, "[]"));
int from = -1;
int to = -1;
for (int i = 0; i < list.size(); i++) {
String refKey = key(list.get(i).url);
if (refKey.equals(first)) {
from = i;
} else if (refKey.equals(second)) {
to = i;
}
}
if (from < 0 || to < 0) {
return;
}
Ref moved = list.get(from);
list.set(from, list.get(to));
list.set(to, moved);
write(context, name, list);
}
// ------------------------------------------------------------------ storage

private static List<Ref> read(String raw) {
List<Ref> list = new ArrayList<Ref>();
Set<String> seen = new LinkedHashSet<String>();
try {
JSONArray array = new JSONArray(raw == null ? "[]" : raw);
for (int i = 0; i < array.length(); i++) {
Object entry = array.opt(i);
String url = null;
String name = "";
long time = 0L;
if (entry instanceof JSONObject) {
JSONObject row = (JSONObject) entry;
url = row.optString("u", "");
name = row.optString("n", "");
time = row.optLong("t", 0L);
} else if (entry instanceof String) {
url = (String) entry;
}
String key = key(url);
if (key.length() == 0 || !seen.add(key)) {
continue;
}
list.add(new Ref(url, name, time));
}
} catch (Exception e) {
list.clear();
}
return list;
}

private static void write(Context context, String name, List<Ref> list) {
JSONArray array = new JSONArray();
try {
for (Ref ref : list) {
JSONObject row = new JSONObject();
row.put("u", ref.url);
row.put("n", ref.name);
row.put("t", ref.time);
array.put(row);
}
} catch (Exception e) {
// A collection that cannot be written stays as it was; it is never fatal.
}
store(context).edit().putString(name, array.toString()).apply();
}
}
