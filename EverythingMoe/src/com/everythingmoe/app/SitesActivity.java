package com.everythingmoe.app;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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
private HorizontalScrollView chipStrip;
private View chipSelected;
private String activeGroup = "";
private final List<Catalog.Site> items = new ArrayList<Catalog.Site>();
/** The list and the frame a lifted site floats over. */
private GridView siteGrid;
private FrameLayout contentHost;
/** The neighbouring subcategories, drawn under the edge a swipe is pulling in. */
private GridView peekGrid;
private SiteAdapter peekAdapter;
private boolean peekShown;
private int peekDirection;

private final Handler dragHandler = new Handler(Looper.getMainLooper());
private View dragCard;
private ImageView dragGhost;
private View dragHighlight;
private View dragTargetCard;
private int dragFromIndex = -1;
private int dragTargetIndex = -1;
private float dragGrabX;
private float dragGrabY;
private float touchRawX;
private float touchRawY;
private boolean pointerDown;
private boolean siteDragActive;
private float swipeStartX;
private float swipeStartY;
private boolean swipeFromGrid;
/** The subcategory walk follows the finger, then settles into the one it chose. */
private boolean groupSwipeDragging;
private boolean groupSwipeAnimating;
/** Bumped by every start and every reset, so a cancelled slide cannot land late. */
private int groupSwipeToken;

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

TextView back = Ui.label(this, R.string.lbl_sym_2190, 24f, Ui.TEXT, false);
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

countLabel = Ui.label(this, R.string.lbl_sym_blank, 11f, Ui.ACCENT, false);
titles.addView(countLabel);
bar.addView(titles, new LinearLayout.LayoutParams(0,
ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

if (HISTORY.equals(special)) {
// Emptying the collection touches nothing else: the sites stay where they are.
final TextView clear = Ui.label(this, R.string.lbl_clear, 12f, Ui.TEXT_DIM, true);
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
chipStrip = strip;
chipBar = new LinearLayout(this);
chipBar.setOrientation(LinearLayout.HORIZONTAL);
chipBar.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 8));
strip.addView(chipBar);
root.addView(strip);
buildChips();
}

contentHost = new FrameLayout(this);
root.addView(contentHost, new LinearLayout.LayoutParams(
ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

siteGrid = new GridView(this);
siteGrid.setNumColumns(2);
siteGrid.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 16));
siteGrid.setClipToPadding(false);
adapter = new SiteAdapter(this);
adapter.setShowTime(HISTORY.equals(special));
// Inside a collection a pin changes the list itself, so the row is
// reloaded once the tap has been handled rather than mid-draw.
adapter.setOnPin(new SiteAdapter.OnPin() {
@Override
public void onPin(boolean pinned) {
adapter.notifyDataSetChanged();
if (special != null) {
siteGrid.post(new Runnable() {
@Override
public void run() {
load();
}
});
}
}
});
siteGrid.setAdapter(adapter);

adapter.setOnSiteLongPress(new SiteAdapter.OnSiteLongPress() {
@Override
public boolean onSiteLongPress(View view, int position) {
return startSiteDrag(view, position);
}
});
contentHost.addView(siteGrid, new FrameLayout.LayoutParams(
ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

// The live subcategory sits on top of its two neighbours, so a pull already
// uncovers the next one instead of an empty edge.
peekGrid = new GridView(this);
peekGrid.setNumColumns(2);
peekGrid.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 16));
peekGrid.setClipToPadding(false);
peekGrid.setVerticalScrollBarEnabled(false);
peekAdapter = new SiteAdapter(this);
peekAdapter.setShowTime(HISTORY.equals(special));
peekGrid.setAdapter(peekAdapter);
peekGrid.setVisibility(View.INVISIBLE);
contentHost.addView(peekGrid, 0, new FrameLayout.LayoutParams(
ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

emptyLabel = Ui.centered(this, "", 13f, Ui.TEXT_DIM);
emptyLabel.setPadding(Ui.dp(this, 36), 0, Ui.dp(this, 36), 0);
emptyLabel.setVisibility(View.GONE);
contentHost.addView(emptyLabel, new FrameLayout.LayoutParams(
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
chipSelected = null;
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
chooseGroup(group);
}
});
LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
lp.rightMargin = Ui.dp(this, 8);
chipBar.addView(chip, lp);
if (chosen) {
chipSelected = chip;
}
}

/** The chips and the grid as one subcategory, with the grid back at its top. */
private void applyGroup(String group) {
activeGroup = group;
buildChips();
reload();
if (siteGrid != null) {
siteGrid.setSelection(0);
// A new subcategory starts at its own top, never at the row the previous
// one happened to be showing.
siteGrid.post(new Runnable() {
@Override
public void run() {
if (siteGrid != null) {
siteGrid.setSelectionFromTop(0, 0);
}
}
});
}
if (chipBar != null) {
chipBar.setTranslationX(0f);
}
if (chipStrip != null && chipSelected != null) {
final View chip = chipSelected;
chipStrip.post(new Runnable() {
@Override
public void run() {
chipStrip.smoothScrollTo(Math.max(0, chip.getLeft() - Ui.dp(SitesActivity.this, 16)), 0);
}
});
}
}

/** The subcategory chips in order, the whole section first. */
private List<String> groupLabels() {
List<String> labels = new ArrayList<String>();
labels.add("");
if (section != null) {
labels.addAll(section.groups());
}
return labels;
}

/** Whether a sideways step lands on another subcategory or on an edge. */
private boolean canStep(int step) {
List<String> labels = groupLabels();
if (chipBar == null || step == 0 || labels.size() < 2) {
return false;
}
int current = labels.indexOf(activeGroup);
if (current < 0) {
current = 0;
}
int next = current + step;
return next >= 0 && next < labels.size();
}

/**
 * A sideways swipe walks the subcategory chips, towards the end for a left
 * swipe, so a large section can be browsed with one hand. The grid leaves the
 * way the finger pushed it and the next subcategory comes in from the far
 * side, so the change is seen rather than jumped over.
 */
private void stepGroup(int step) {
List<String> labels = groupLabels();
if (chipBar == null || step == 0 || labels.size() < 2) {
return;
}
int current = labels.indexOf(activeGroup);
if (current < 0) {
current = 0;
}
int next = current + step;
if (next < 0 || next >= labels.size()) {
if (contentHost != null) {
contentHost.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
}
return;
}
if (contentHost != null) {
contentHost.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
}
int direction = step > 0 ? 1 : -1;
groupSwipeDragging = false;
if (peekShown) {
finishGroupSwipe(labels.get(next), direction, finishDuration());
} else {
slideGroup(labels.get(next), direction);
}
}

/** The rest of the way, timed by how much of it the finger has already gone. */
private int finishDuration() {
float width = siteGrid == null || siteGrid.getWidth() <= 0 ? 1f : siteGrid.getWidth();
float done = Math.min(1f, Math.abs(siteGrid.getTranslationX()) / width);
return (int) (190f - 80f * done);
}

/** The subcategory one step away, or null at the first and last chip. */
private String neighbourGroup(int step) {
List<String> labels = groupLabels();
int current = labels.indexOf(activeGroup);
if (current < 0) {
current = 0;
}
int next = current + step;
return next >= 0 && next < labels.size() ? labels.get(next) : null;
}

/** Lays the neighbour subcategory under the edge this step would come from. */
private void showPeek(String group, int direction) {
if (peekGrid == null || peekAdapter == null || section == null || contentHost == null) {
return;
}
float width = Math.max(1f, contentHost.getWidth());
String query = filterField == null ? "" : filterField.getText().toString();
List<Catalog.Site> sites = SiteOrder.apply(this, section.id, matching(groupSites(group), query));
peekAdapter.setShowTime(HISTORY.equals(special));
peekAdapter.setItems(sites);
peekGrid.setSelectionFromTop(0, 0);
peekGrid.setAlpha(1f);
peekGrid.setTranslationX(direction * width);
peekGrid.setVisibility(View.VISIBLE);
peekShown = true;
peekDirection = direction;
}

/** The preview is only ever drawn while a pull is asking for it. */
private void hidePeek() {
peekShown = false;
if (peekGrid != null) {
peekGrid.setVisibility(View.INVISIBLE);
peekGrid.setTranslationX(0f);
}
}

/** How far a finger drags the grid, damped so it never runs away. */
private float followPull(float dx) {
float width = siteGrid == null || siteGrid.getWidth() <= 0
? Ui.dp(this, 320) : siteGrid.getWidth();
float limit = width * 0.58f;
return Math.max(-limit, Math.min(limit, dx * 0.6f));
}

/** The old subcategory slides off, the new one slides in from the other edge. */
private void slideGroup(final String group, final int direction) {
if (siteGrid == null || siteGrid.getWidth() <= 0) {
applyGroup(group);
return;
}
final float width = siteGrid.getWidth();
final int token = ++groupSwipeToken;
groupSwipeAnimating = true;
siteGrid.animate().cancel();
siteGrid.animate()
.translationX(-direction * width * 0.9f)
.alpha(0.3f)
.setDuration(90)
.setInterpolator(new DecelerateInterpolator(2f))
.withEndAction(new Runnable() {
@Override
public void run() {
if (token != groupSwipeToken) {
return;
}
applyGroup(group);
siteGrid.setTranslationX(direction * width * 0.9f);
siteGrid.setAlpha(0.3f);
siteGrid.animate()
.translationX(0f)
.alpha(1f)
.setDuration(150)
.setInterpolator(new OvershootInterpolator(0.4f))
.withEndAction(new Runnable() {
@Override
public void run() {
if (token == groupSwipeToken) {
groupSwipeAnimating = false;
siteGrid.setVerticalScrollBarEnabled(true);
}
}
})
.start();
}
})
.start();
}

/**
 * The step the finger was already drawing: the neighbour finishes coming in and
 * the page that was leaving goes the rest of the way, then they are swapped.
 */
private void finishGroupSwipe(final String group, final int direction, int duration) {
if (siteGrid == null || siteGrid.getWidth() <= 0) {
applyGroup(group);
hidePeek();
return;
}
final int token = ++groupSwipeToken;
groupSwipeAnimating = true;
final float width = Math.max(1f, siteGrid.getWidth());
siteGrid.animate().cancel();
siteGrid.animate()
.translationX(-direction * width)
.setDuration(duration)
.setInterpolator(new DecelerateInterpolator(2f))
.withEndAction(new Runnable() {
@Override
public void run() {
if (token != groupSwipeToken) {
return;
}
applyGroup(group);
siteGrid.setTranslationX(0f);
siteGrid.setAlpha(1f);
siteGrid.setVerticalScrollBarEnabled(true);
groupSwipeAnimating = false;
if (contentHost != null) {
// The grid takes the new rows over one frame later, once it is at its top.
contentHost.post(new Runnable() {
@Override
public void run() {
if (token == groupSwipeToken) {
hidePeek();
}
}
});
} else {
hidePeek();
}
}
})
.start();
if (peekShown && peekGrid != null) {
peekGrid.animate().cancel();
peekGrid.animate()
.translationX(0f)
.setDuration(duration)
.setInterpolator(new DecelerateInterpolator(2f))
.start();
}
if (chipBar != null) {
chipBar.animate().translationX(0f).setDuration(duration).start();
}
}

/** A pull that came back, and a pull at an edge that never went anywhere. */
private void snapGroupSwipe() {
if (siteGrid == null) {
return;
}
final int token = ++groupSwipeToken;
groupSwipeAnimating = true;
siteGrid.animate().cancel();
siteGrid.animate()
.translationX(0f)
.alpha(1f)
.setDuration(130)
.setInterpolator(new DecelerateInterpolator(2f))
.withEndAction(new Runnable() {
@Override
public void run() {
if (token == groupSwipeToken) {
groupSwipeAnimating = false;
siteGrid.setVerticalScrollBarEnabled(true);
hidePeek();
}
}
})
.start();
if (peekShown && peekGrid != null) {
peekGrid.animate().cancel();
peekGrid.animate()
.translationX(peekDirection * Math.max(1f, siteGrid.getWidth()))
.setDuration(130)
.setInterpolator(new DecelerateInterpolator(2f))
.start();
}
if (chipBar != null) {
chipBar.animate().translationX(0f).setDuration(130).start();
}
}

/** A new touch starts from a still grid, whichever animation was left running. */
private void settleGroupSwipe() {
groupSwipeToken++;
if (siteGrid != null) {
siteGrid.animate().cancel();
siteGrid.setTranslationX(0f);
siteGrid.setAlpha(1f);
siteGrid.setScaleX(1f);
siteGrid.setScaleY(1f);
siteGrid.setVerticalScrollBarEnabled(true);
}
if (chipBar != null) {
chipBar.animate().cancel();
chipBar.setTranslationX(0f);
}
groupSwipeDragging = false;
groupSwipeAnimating = false;
hidePeek();
}

/** A tapped chip takes the same path as a swiped one, from the side it sits on. */
private void chooseGroup(String group) {
if (group.equals(activeGroup) || groupSwipeAnimating) {
return;
}
List<String> labels = groupLabels();
int from = labels.indexOf(activeGroup);
int to = labels.indexOf(group);
if (from < 0) {
from = 0;
}
if (to < 0) {
to = 0;
}
int direction = to > from ? 1 : -1;
if (canStep(direction)) {
showPeek(group, direction);
finishGroupSwipe(group, direction, 200);
} else {
slideGroup(group, direction);
}
}

/**
 * Whether the finger has already chosen the walk. A diagonal counts, because a
 * swipe that leans a little is still a sideways hand, and the list is left
 * alone from this frame on so it cannot scroll under the same gesture.
 */
private boolean groupSwipeWanted(MotionEvent event) {
float dx = event.getRawX() - swipeStartX;
float dy = event.getRawY() - swipeStartY;
return !groupSwipeAnimating && Math.abs(dx) >= Ui.dp(this, 10)
&& Math.abs(dx) > Math.abs(dy) * 0.85f;
}

/**
 * The grid already holds a press and a scroll of its own by the time the lean
 * is measured, so it is handed a cancel: the card drops out of the press and
 * the list stops, and the rest of the gesture belongs to the walk.
 */
private void beginGroupSwipe(MotionEvent event) {
groupSwipeDragging = true;
if (siteGrid == null) {
return;
}
siteGrid.animate().cancel();
// The grid may have taken a press of its own on the way in; its bar would
// flash under a walk that is not scrolling anything.
siteGrid.setVerticalScrollBarEnabled(false);
MotionEvent cancel = MotionEvent.obtain(event);
cancel.setAction(MotionEvent.ACTION_CANCEL);
try {
super.dispatchTouchEvent(cancel);
} catch (RuntimeException ignored) {
// A cancel with nothing to cancel is not an error.
}
cancel.recycle();
if (siteGrid != null) {
siteGrid.animate().cancel();
siteGrid.setTranslationX(0f);
siteGrid.setAlpha(1f);
siteGrid.setPivotX(siteGrid.getWidth() / 2f);
siteGrid.setPivotY(0f);
}
int direction = event.getRawX() - swipeStartX < 0 ? 1 : -1;
String neighbour = canStep(direction) ? neighbourGroup(direction) : null;
if (neighbour != null) {
showPeek(neighbour, direction);
}
}

/**
 * The grid and the chips trail the finger, and the neighbour is uncovered at the
 * same rate: the further the pull goes, the more of it comes in from that side.
 */
private void followGroupSwipe(MotionEvent event) {
if (siteGrid == null || chipBar == null) {
return;
}
float dx = event.getRawX() - swipeStartX;
float width = Math.max(1f, siteGrid.getWidth());
int wanted = dx < 0 ? 1 : -1;
if (peekShown && wanted != peekDirection && Math.abs(dx) > Ui.dp(this, 24)) {
// The hand turned around, so the neighbour on the other side takes over.
String other = canStep(wanted) ? neighbourGroup(wanted) : null;
if (other != null) {
showPeek(other, wanted);
} else {
hidePeek();
}
}
float pull;
if (peekShown) {
pull = Math.max(-width * 0.92f, Math.min(width * 0.92f, dx * 0.85f));
peekGrid.setTranslationX(pull + peekDirection * width);
siteGrid.setAlpha(1f);
} else {
pull = followPull(dx);
if (!canStep(wanted)) {
pull *= 0.2f;
}
siteGrid.setAlpha(1f - Math.min(0.3f, Math.abs(pull) / (width * 2.2f)));
}
siteGrid.setTranslationX(pull);
chipBar.setTranslationX(pull * 0.16f);
}

/** A lift ends the walk: far enough and sideways is a step, anything else springs back. */
private void endGroupSwipe(MotionEvent event) {
float dx = event.getRawX() - swipeStartX;
float dy = event.getRawY() - swipeStartY;
int step = dx < 0 ? 1 : -1;
if (Math.abs(dx) > Math.abs(dy) * 0.7f && Math.abs(dx) > Ui.dp(this, 48)) {
if (canStep(step)) {
stepGroup(step);
return;
}
if (contentHost != null) {
contentHost.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
}
}
snapGroupSwipe();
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
return groupSites(activeGroup);
}

/** The sites of one subcategory, before the saved order is laid over them. */
private List<Catalog.Site> groupSites(String group) {
List<Catalog.Site> out = new ArrayList<Catalog.Site>();
if (section == null) {
return out;
}
if (group == null || group.length() == 0) {
out.addAll(section.sites);
return out;
}
for (Catalog.Site site : section.sites) {
if (group.equals(site.group)) {
out.add(site);
}
}
return out;
}

/** The rows a query keeps, by the same test the filter field uses. */
private List<Catalog.Site> matching(List<Catalog.Site> list, String query) {
String needle = query == null ? "" : query.trim().toLowerCase(Locale.US);
if (needle.length() == 0) {
return list;
}
List<Catalog.Site> out = new ArrayList<Catalog.Site>();
for (Catalog.Site site : list) {
if (site.name.toLowerCase(Locale.US).contains(needle)
|| site.domain().toLowerCase(Locale.US).contains(needle)
|| (site.tags != null && site.tags.toLowerCase(Locale.US).contains(needle))) {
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

/** The count line, and the one hint the site grid carries: a card can move. */
private void setCount(int count) {
String line = count + (count == 1 ? " site" : " sites");
if (count > 1) {
line += " \u00b7 Long-press to swap";
}
if (chipBar != null) {
line += " \u00b7 Swipe for subcategories";
}
countLabel.setText(line);
}
private void load() {
items.clear();
if (FAVOURITES.equals(special)) {
items.addAll(resolve(Collections.favourites(this)));
} else if (HISTORY.equals(special)) {
items.addAll(resolve(Collections.history(this)));
} else {
items.addAll(SiteOrder.apply(this, section.id, sourceSites()));
}
adapter.setItems(items);

if (items.isEmpty()) {
countLabel.setText("0 sites");
emptyLabel.setText(emptyMessage());
emptyLabel.setVisibility(View.VISIBLE);
} else {
setCount(items.size());
emptyLabel.setVisibility(View.GONE);
}
}

/**
 * Lifts a site card out of the grid. Every site row can take this path, inside a
 * section or a collection; a search filter has to be cleared first, because the
 * cards on screen are then a view of the list rather than the list itself.
 */
private boolean startSiteDrag(View card, int position) {
if (siteDragActive || !pointerDown || card == null || position < 0
|| position >= items.size() || items.size() < 2 || contentHost == null
|| siteGrid == null) {
return false;
}
if (touchRawX != 0 && Math.abs(touchRawX - swipeStartX) > Ui.dp(this, 16)) {
// The press already slid sideways: that is the subcategory walk, not a card.
return false;
}
settleGroupSwipe();
if (filterField != null && filterField.getText().toString().trim().length() > 0) {
android.widget.Toast.makeText(this, "Clear the filter to move sites",
android.widget.Toast.LENGTH_SHORT).show();
return true;
}
if (card.getWidth() <= 0 || card.getHeight() <= 0) {
return false;
}
Bitmap snapshot = Bitmap.createBitmap(card.getWidth(), card.getHeight(),
Bitmap.Config.ARGB_8888);
card.draw(new Canvas(snapshot));
int[] cardAt = new int[2];
card.getLocationOnScreen(cardAt);
int[] hostAt = new int[2];
contentHost.getLocationOnScreen(hostAt);
dragCard = card;
dragFromIndex = position;
dragTargetIndex = position;
dragGrabX = touchRawX - cardAt[0];
dragGrabY = touchRawY - cardAt[1];
dragHighlight = new View(this);
dragHighlight.setBackground(Ui.rim(this, Ui.ACCENT, 14f));
dragHighlight.setVisibility(View.INVISIBLE);
dragHighlight.setClickable(false);
dragHighlight.setFocusable(false);
dragHighlight.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
contentHost.addView(dragHighlight, new FrameLayout.LayoutParams(0, 0));
ImageView ghost = new ImageView(this);
ghost.setImageBitmap(snapshot);
ghost.setScaleType(ImageView.ScaleType.FIT_XY);
ghost.setAlpha(0.96f);
ghost.setElevation(Ui.dp(this, 14));
ghost.setClickable(false);
ghost.setFocusable(false);
ghost.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
contentHost.addView(ghost, new FrameLayout.LayoutParams(
card.getWidth(), card.getHeight()));
ghost.setX(cardAt[0] - hostAt[0]);
ghost.setY(cardAt[1] - hostAt[1]);
dragGhost = ghost;
card.setAlpha(0.28f);
siteDragActive = true;
siteGrid.requestDisallowInterceptTouchEvent(true);
card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
dragHandler.post(dragAutoScroll);
return true;
}

private void updateSiteDrag() {
if (!siteDragActive || dragGhost == null || contentHost == null) {
return;
}
int[] hostAt = new int[2];
contentHost.getLocationOnScreen(hostAt);
dragGhost.setX(touchRawX - hostAt[0] - dragGrabX);
dragGhost.setY(touchRawY - hostAt[1] - dragGrabY);
updateSiteTarget();
}

/** The card under the finger; ties go to the nearest centre, so gaps work. */
private void updateSiteTarget() {
if (!siteDragActive || siteGrid == null || contentHost == null) {
return;
}
int[] gridAt = new int[2];
siteGrid.getLocationOnScreen(gridAt);
boolean insideGrid = touchRawX >= gridAt[0]
&& touchRawX <= gridAt[0] + siteGrid.getWidth()
&& touchRawY >= gridAt[1]
&& touchRawY <= gridAt[1] + siteGrid.getHeight();
int first = siteGrid.getFirstVisiblePosition();
int target = -1;
View targetView = null;
float bestScore = Float.MAX_VALUE;
for (int i = 0; i < siteGrid.getChildCount(); i++) {
View child = siteGrid.getChildAt(i);
int[] at = new int[2];
child.getLocationOnScreen(at);
boolean inside = touchRawX >= at[0] && touchRawX <= at[0] + child.getWidth()
&& touchRawY >= at[1] && touchRawY <= at[1] + child.getHeight();
float dx = touchRawX - (at[0] + child.getWidth() / 2f);
float dy = touchRawY - (at[1] + child.getHeight() / 2f);
float score = dx * dx + dy * dy;
if (inside) {
score = -1f;
}
if ((inside || insideGrid) && score < bestScore) {
bestScore = score;
target = first + i;
targetView = child;
}
}
if (target < 0 || target >= items.size()) {
target = -1;
targetView = null;
}
dragTargetIndex = target;
if (dragHighlight == null) {
return;
}
if (target < 0 || target == dragFromIndex || targetView == null) {
dragHighlight.setVisibility(View.INVISIBLE);
dragTargetCard = null;
return;
}
int[] at = new int[2];
targetView.getLocationOnScreen(at);
int[] hostAt = new int[2];
contentHost.getLocationOnScreen(hostAt);
dragHighlight.setX(at[0] - hostAt[0]);
dragHighlight.setY(at[1] - hostAt[1]);
FrameLayout.LayoutParams lp =
(FrameLayout.LayoutParams) dragHighlight.getLayoutParams();
lp.width = targetView.getWidth();
lp.height = targetView.getHeight();
dragHighlight.setLayoutParams(lp);
dragHighlight.setVisibility(View.VISIBLE);
dragTargetCard = targetView;
}

/** Scrolls while a card is held near the top or the bottom edge of the grid. */
private final Runnable dragAutoScroll = new Runnable() {
@Override
public void run() {
if (!siteDragActive || siteGrid == null) {
return;
}
int[] at = new int[2];
siteGrid.getLocationOnScreen(at);
int edge = Ui.dp(SitesActivity.this, 56);
int step = Ui.dp(SitesActivity.this, 10);
if (touchRawY > at[1] && touchRawY < at[1] + edge) {
siteGrid.scrollListBy(-step);
} else if (touchRawY > at[1] + siteGrid.getHeight() - edge
&& touchRawY < at[1] + siteGrid.getHeight()) {
siteGrid.scrollListBy(step);
}
updateSiteTarget();
dragHandler.postDelayed(this, 32);
}
};

/** Drops the lifted card: the two sites exchange places and the order is stored. */
private void finishSiteDrag(boolean cancel) {
if (!siteDragActive) {
return;
}
siteDragActive = false;
pointerDown = false;
dragHandler.removeCallbacks(dragAutoScroll);
if (siteGrid != null) {
siteGrid.requestDisallowInterceptTouchEvent(false);
}
if (dragCard != null) {
dragCard.setAlpha(1f);
}
if (contentHost != null) {
if (dragGhost != null) {
contentHost.removeView(dragGhost);
}
if (dragHighlight != null) {
contentHost.removeView(dragHighlight);
}
}
int from = dragFromIndex;
int to = dragTargetIndex;
dragGhost = null;
dragHighlight = null;
dragTargetCard = null;
dragCard = null;
dragFromIndex = -1;
dragTargetIndex = -1;
if (cancel || from < 0 || to < 0 || from == to
|| from >= items.size() || to >= items.size()) {
return;
}
String movedUrl = items.get(from).url;
String targetUrl = items.get(to).url;
if (FAVOURITES.equals(special)) {
Collections.swapFavourite(this, movedUrl, targetUrl);
} else if (HISTORY.equals(special)) {
Collections.swapHistory(this, movedUrl, targetUrl);
} else if (section != null) {
Catalog.Section full = Catalog.byId(this, section.id, true);
if (full != null) {
SiteOrder.swap(this, section.id, full.sites, movedUrl, targetUrl);
}
}
final int keepFirst = siteGrid == null ? 0 : siteGrid.getFirstVisiblePosition();
final View firstChild = siteGrid == null ? null : siteGrid.getChildAt(0);
final int keepTop = firstChild == null ? 0 : firstChild.getTop();
load();
if (siteGrid != null) {
siteGrid.post(new Runnable() {
@Override
public void run() {
siteGrid.setSelectionFromTop(keepFirst, keepTop);
}
});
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
setCount(items.size());
emptyLabel.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
return;
}
List<Catalog.Site> matches = matching(items, query);
adapter.setItems(matches);
countLabel.setText(matches.size() + " of " + items.size() + " sites");
emptyLabel.setText("Nothing matches that filter");
emptyLabel.setVisibility(matches.isEmpty() && !items.isEmpty() ? View.VISIBLE : View.GONE);
}
/**
 * The card may be scrolled away or recycled before it sees the finger lift, so
 * the activity finishes the drag from the stream every touch already passes through.
 */
@Override
public boolean dispatchTouchEvent(MotionEvent event) {
int action = event.getActionMasked();
touchRawX = event.getRawX();
touchRawY = event.getRawY();
if (action == MotionEvent.ACTION_DOWN) {
pointerDown = true;
// A step already on its way is left to land; only a still grid is settled.
if (!groupSwipeAnimating) {
settleGroupSwipe();
}
swipeStartX = event.getRawX();
swipeStartY = event.getRawY();
swipeFromGrid = false;
if (contentHost != null && contentHost.getWidth() > 0) {
int[] origin = new int[2];
contentHost.getLocationOnScreen(origin);
swipeFromGrid = swipeStartX >= origin[0] && swipeStartX <= origin[0] + contentHost.getWidth()
&& swipeStartY >= origin[1] && swipeStartY <= origin[1] + contentHost.getHeight();
}
return super.dispatchTouchEvent(event);
}
// Once the finger has chosen the walk the rest of the stream is taken here,
// so a diagonal swipe cannot also scroll the list under the moving grid.
if (swipeFromGrid && !siteDragActive) {
if (action == MotionEvent.ACTION_MOVE) {
if (!groupSwipeDragging && groupSwipeWanted(event)) {
beginGroupSwipe(event);
}
if (groupSwipeDragging) {
followGroupSwipe(event);
return true;
}
} else if (groupSwipeDragging && action == MotionEvent.ACTION_UP) {
pointerDown = false;
endGroupSwipe(event);
return true;
} else if (groupSwipeDragging && action == MotionEvent.ACTION_CANCEL) {
pointerDown = false;
snapGroupSwipe();
return true;
}
}
boolean handled = super.dispatchTouchEvent(event);
if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
pointerDown = false;
}
if (siteDragActive) {
if (action == MotionEvent.ACTION_MOVE) {
updateSiteDrag();
} else if (action == MotionEvent.ACTION_UP) {
finishSiteDrag(false);
} else if (action == MotionEvent.ACTION_CANCEL) {
finishSiteDrag(true);
}
}
return handled;
}

@Override
protected void onPause() {
finishSiteDrag(true);
settleGroupSwipe();
dragHandler.removeCallbacks(dragAutoScroll);
super.onPause();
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
