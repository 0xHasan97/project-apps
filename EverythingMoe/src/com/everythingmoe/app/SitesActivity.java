package com.everythingmoe.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SitesActivity extends Activity {

static final String EXTRA_SECTION = "section";
/** Two collections that point at the catalogue instead of being part of it. */
static final String FAVOURITES = "favourite";
static final String HISTORY = "history";

private Catalog.Section section;
private String special;
private SiteAdapter adapter;
private TextView countLabel;
private TextView emptyLabel;
private EditText filterField;
private LinearLayout chipBar;
private String activeGroup = "";
private final List<Catalog.Site> items = new ArrayList<Catalog.Site>();

/** The theme this screen was drawn with, so a change can rebuild it. */
private int paintedTheme;

@Override
protected void onCreate(Bundle savedInstanceState) {
super.onCreate(savedInstanceState);
getWindow().setStatusBarColor(Ui.BG);
Themes.apply(this);
paintedTheme = Themes.stamp(this);
getWindow().setNavigationBarColor(Ui.BG);

String sectionId = getIntent().getStringExtra(EXTRA_SECTION);
special = FAVOURITES.equals(sectionId) || HISTORY.equals(sectionId) ? sectionId : null;
section = special != null ? null
: Catalog.byId(this, sectionId == null ? "" : sectionId,
Extras.nsfwEnabled(this));

LinearLayout root = new LinearLayout(this);
root.setOrientation(LinearLayout.VERTICAL);
root.setBackground(Ui.background(this));

LinearLayout bar = new LinearLayout(this);
bar.setOrientation(LinearLayout.HORIZONTAL);
bar.setGravity(Gravity.CENTER_VERTICAL);
bar.setPadding(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 6));

TextView back = Ui.label(this, "\u2190", 24f, Ui.TEXT, false);
back.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
back.setOnClickListener(new View.OnClickListener() {
@Override
public void onClick(View v) {
finish();
}
});
bar.addView(back);

LinearLayout titles = new LinearLayout(this);
titles.setOrientation(LinearLayout.VERTICAL);
TextView title = Ui.label(this, titleText(), 20f, Ui.TEXT, true);
titles.addView(title);

countLabel = Ui.label(this, "", 11f, Ui.ACCENT, false);
titles.addView(countLabel);
bar.addView(titles, new LinearLayout.LayoutParams(0,
ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

if (HISTORY.equals(special)) {
// Emptying the collection touches nothing else: the sites stay where they are.
final TextView clear = Ui.label(this, "Clear", 12f, Ui.TEXT_DIM, true);
clear.setGravity(Gravity.CENTER);
clear.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
clear.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
clear.setOnClickListener(new View.OnClickListener() {
@Override
public void onClick(View v) {
askClearHistory();
}
});
bar.addView(clear);
}
root.addView(bar);

filterField = new EditText(this);
filterField.setHint("Filter " + titleText().toLowerCase(Locale.US));
filterField.setHintTextColor(Ui.HINT);
filterField.setTextColor(Ui.TEXT);
filterField.setTextSize(14f);
filterField.setSingleLine(true);
filterField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
filterField.setBackground(Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 12f));
filterField.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
LinearLayout.LayoutParams filterLp = new LinearLayout.LayoutParams(
ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
filterLp.leftMargin = Ui.dp(this, 20);
filterLp.rightMargin = Ui.dp(this, 20);
filterLp.bottomMargin = Ui.dp(this, 8);
root.addView(filterField, filterLp);

if (section != null && section.groups().size() > 1) {
HorizontalScrollView strip = new HorizontalScrollView(this);
strip.setHorizontalScrollBarEnabled(false);
chipBar = new LinearLayout(this);
chipBar.setOrientation(LinearLayout.HORIZONTAL);
chipBar.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 8));
strip.addView(chipBar);
root.addView(strip);
buildChips();
}

FrameLayout content = new FrameLayout(this);
root.addView(content, new LinearLayout.LayoutParams(
ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

GridView grid = new GridView(this);
grid.setNumColumns(2);
grid.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 16));
grid.setClipToPadding(false);
adapter = new SiteAdapter(this);
adapter.setShowTime(HISTORY.equals(special));
// Inside a collection a pin changes the list itself, so the row is
// reloaded once the tap has been handled rather than mid-draw.
adapter.setOnPin(new SiteAdapter.OnPin() {
@Override
public void onPin(boolean pinned) {
adapter.notifyDataSetChanged();
if (special != null) {
grid.post(new Runnable() {
@Override
public void run() {
load();
}
});
}
}
});
grid.setAdapter(adapter);
content.addView(grid, new FrameLayout.LayoutParams(
ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

emptyLabel = Ui.centered(this, "", 13f, Ui.TEXT_DIM);
emptyLabel.setPadding(Ui.dp(this, 36), 0, Ui.dp(this, 36), 0);
emptyLabel.setVisibility(View.GONE);
content.addView(emptyLabel, new FrameLayout.LayoutParams(
ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
Gravity.CENTER));

setContentView(root);
SystemBars.install(this, root);


load();

filterField.addTextChangedListener(new TextWatcher() {
@Override
public void beforeTextChanged(CharSequence s, int start, int count, int after) {
}

@Override
public void onTextChanged(CharSequence s, int start, int before, int count) {
applyFilter(s.toString());
}

@Override
public void afterTextChanged(Editable s) {
}
});
}

private void buildChips() {
if (chipBar == null) {
return;
}
chipBar.removeAllViews();
addChip("All", "");
for (String group : section.groups()) {
addChip(group, group);
}
}

private void addChip(final String label, final String group) {
final boolean chosen = activeGroup.equals(group);
TextView chip = Ui.label(this, label, 12f, chosen ? Ui.ON_ACCENT : Ui.TEXT_DIM, chosen);
chip.setGravity(Gravity.CENTER);
chip.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
chip.setBackground(chosen ? Ui.solid(this, Ui.ACCENT, 20f)
: Ui.rounded(this, Ui.SURFACE, Ui.STROKE, 20f));
chip.setOnClickListener(new View.OnClickListener() {
@Override
public void onClick(View v) {
if (activeGroup.equals(group)) {
return;
}
activeGroup = group;
buildChips();
reload();
}
});
LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
lp.rightMargin = Ui.dp(this, 8);
chipBar.addView(chip, lp);
}

private void reload() {
load();
if (filterField != null && filterField.getText().toString().trim().length() > 0) {
applyFilter(filterField.getText().toString());
}
}

private String titleText() {
if (FAVOURITES.equals(special)) {
return "Favourite";
}
if (HISTORY.equals(special)) {
return "History";
}
return section == null ? "Sites" : section.shortName;
}

/** The catalogue itself, for a normal section. */
private List<Catalog.Site> sourceSites() {
if (section == null) {
return new ArrayList<Catalog.Site>();
}
if (activeGroup.length() == 0) {
return section.sites;
}
List<Catalog.Site> out = new ArrayList<Catalog.Site>();
for (Catalog.Site site : section.sites) {
if (activeGroup.equals(site.group)) {
out.add(site);
}
}
return out;
}

/**
 * Turns a collection back into the catalogue rows it points at. A favourite or a
 * visit is only ever an address; the card is still the section's own record, so a
 * site that is renamed or moved in the catalogue shows here as it now is.
 */
private List<Catalog.Site> resolve(List<Collections.Ref> refs) {
List<Catalog.Site> out = new ArrayList<Catalog.Site>();
boolean nsfw = Extras.nsfwEnabled(this);
for (Collections.Ref ref : refs) {
Catalog.Site match = find(ref.url);
if (match == null || (match.nsfw && !nsfw)) {
continue;
}
out.add(match);
}
return out;
}

private Catalog.Site find(String url) {
String key = Collections.key(url);
if (key.length() == 0) {
return null;
}
for (Catalog.Site site : Catalog.allSites(this, true)) {
if (Collections.key(site.url).equals(key)) {
return site;
}
}
return null;
}

private void load() {
items.clear();
if (FAVOURITES.equals(special)) {
items.addAll(resolve(Collections.favourites(this)));
} else if (HISTORY.equals(special)) {
items.addAll(resolve(Collections.history(this)));
} else {
items.addAll(sourceSites());
}
adapter.setItems(items);

if (items.isEmpty()) {
countLabel.setText("0 sites");
emptyLabel.setText(emptyMessage());
emptyLabel.setVisibility(View.VISIBLE);
} else {
countLabel.setText(items.size() + (items.size() == 1 ? " site" : " sites"));
emptyLabel.setVisibility(View.GONE);
}
}

private String emptyMessage() {
if (FAVOURITES.equals(special)) {
return "Nothing pinned yet. The bookmark in the corner of any card adds the site here, and the site stays in its own section.";
}
if (HISTORY.equals(special)) {
return "No sites visited yet. Every site opened from a section is listed here, newest first.";
}
return activeGroup.length() > 0 ? "No sites in this subcategory"
: "No sites in this section";
}

private void askClearHistory() {
if (Collections.history(this).isEmpty()) {
android.widget.Toast.makeText(this, "History is already empty",
android.widget.Toast.LENGTH_SHORT).show();
return;
}
Pop.of(this)
.heading("Clear history")
.body("Every visit is forgotten, so History goes back to empty. The sites stay in their own sections, and anything pinned stays in Favourite.")
.action("Clear history", Ui.RED, new Runnable() {
@Override
public void run() {
Collections.clearHistory(SitesActivity.this);
load();
}
})
.action("Cancel", Ui.TEXT_DIM, null)
.show();
}

private void applyFilter(String query) {
String needle = query == null ? "" : query.trim().toLowerCase(Locale.US);
if (needle.length() == 0) {
adapter.setItems(items);
countLabel.setText(items.size() + (items.size() == 1 ? " site" : " sites"));
emptyLabel.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
return;
}
List<Catalog.Site> matches = new ArrayList<Catalog.Site>();
for (Catalog.Site site : items) {
if (site.name.toLowerCase(Locale.US).contains(needle)
|| site.domain().toLowerCase(Locale.US).contains(needle)
|| (site.tags != null && site.tags.toLowerCase(Locale.US).contains(needle))) {
matches.add(site);
}
}
adapter.setItems(matches);
countLabel.setText(matches.size() + " of " + items.size() + " sites");
emptyLabel.setText("Nothing matches that filter");
emptyLabel.setVisibility(matches.isEmpty() && !items.isEmpty() ? View.VISIBLE : View.GONE);
}
protected void onResume() {

super.onResume();
// A theme picked in Settings rebuilds this screen on the way back.
if (paintedTheme != Themes.stamp(this)) {
recreate();
return;
}
// Pins made on a card, and visits made in the browser, are already stored.
if (special != null) {
load();
}
}
}
