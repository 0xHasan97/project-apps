package com.everythingmoe.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class Catalog {

    static final class Site {
        final String name;
        final String url;
        final String slug;
        final String iconUrl;
        final String tags;
        final String group;
        final int rank;
        final String sectionTitle;
        final boolean nsfw;
        /** A row that is a picture rather than a mark: it fills the whole card. */
        final boolean photo;

        Site(String name, String url, String slug, String iconUrl, String tags, String group,
             int rank, String sectionTitle, boolean nsfw, boolean photo) {
            this.name = name;
            this.url = url;
            this.slug = slug;
            this.iconUrl = iconUrl;
            this.tags = tags;
            this.group = group;
            this.rank = rank;
            this.sectionTitle = sectionTitle;
            this.nsfw = nsfw;
            this.photo = photo;
        }

        String domain() {
            try {
                String host = android.net.Uri.parse(url).getHost();
                if (host == null) {
                    return "";
                }
                return host.startsWith("www.") ? host.substring(4) : host;
            } catch (Exception e) {
                return "";
            }
        }

        String firstTags(int limit) {
            if (tags == null || tags.length() == 0) {
                return "";
            }
            String[] parts = tags.split(",");
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < parts.length && i < limit; i++) {
                String part = parts[i].trim();
                if (part.length() == 0) {
                    continue;
                }
                if (out.length() > 0) {
                    out.append(" \u00b7 ");
                }
                out.append(part);
            }
            return out.toString();
        }
    }

    static final class Section {
        final String id;
        final String title;
        final String shortName;
        final boolean nsfw;
        final List<Site> sites = new ArrayList<Site>();

        Section(String id, String title, String shortName, boolean nsfw) {
            this.id = id;
            this.title = title;
            this.shortName = shortName;
            this.nsfw = nsfw;
        }

        /** The labels the section groups its rows under, in catalogue order. */
        List<String> groups() {
            List<String> out = new ArrayList<String>();
            for (Site site : sites) {
                if (site.group.length() > 0 && !out.contains(site.group)) {
                    out.add(site.group);
                }
            }
            return out;
        }
    }

    private static List<Section> parsed;
    private static List<Section> visible;
    private static List<Site> flatAll;
    private static List<Site> flatVisible;

    private Catalog() {
    }

    /** Every section, including the ones hidden behind the NSFW switch. */
    static synchronized List<Section> allSections(Context context) {
        if (parsed == null) {
            parsed = parse(context);
        }
        return parsed;
    }

    static synchronized List<Section> sections(Context context, boolean includeNsfw) {
        if (includeNsfw) {
            return allSections(context);
        }
        if (visible == null) {
            List<Section> filtered = new ArrayList<Section>();
            for (Section section : allSections(context)) {
                if (section.nsfw) {
                    continue;
                }
                Section copy = new Section(section.id, section.title, section.shortName, false);
                for (Site site : section.sites) {
                    if (!site.nsfw) {
                        copy.sites.add(site);
                    }
                }
                filtered.add(copy);
            }
            visible = filtered;
        }
        return visible;
    }

    static synchronized List<Site> allSites(Context context, boolean includeNsfw) {
        if (includeNsfw) {
            if (flatAll == null) {
                flatAll = flatten(allSections(context));
            }
            return flatAll;
        }
        if (flatVisible == null) {
            flatVisible = flatten(sections(context, false));
        }
        return flatVisible;
    }

    private static List<Site> flatten(List<Section> sections) {
        List<Site> flat = new ArrayList<Site>();
        for (Section section : sections) {
            flat.addAll(section.sites);
        }
        return flat;
    }

    /**
     * The sections whose cards are people rather than sites. Their pictures are the
     * optional account pack, not the site-logo pack.
     */
    static boolean accounts(Section section) {
        return "ofaccts".equals(section.id)
                || "redditaccts".equals(section.id)
                || "twitteraccts".equals(section.id);
    }

    /**
     * The rule for both packs: an account row is any row that draws a picture card,
     * either because its section is an account section or because the row itself is
     * marked photo. Every other row is a logo row. So a new account site goes to
     * accounts.zip by being marked photo, and a new ordinary site goes to logos.zip
     * by leaving the mark off.
     */
    static boolean accountSite(Section section, Site site) {
        return accounts(section) || site.photo;
    }

    /** Every ordinary site row, the ones the logo pack answers for. */
    static List<Site> logoSites(Context context, boolean includeNsfw) {
        List<Site> flat = new ArrayList<Site>();
        for (Section section : sections(context, includeNsfw)) {
            for (Site site : section.sites) {
                if (!accountSite(section, site)) {
                    flat.add(site);
                }
            }
        }
        return flat;
    }

    /** Every account row, the ones the optional account photo pack answers for. */
    static List<Site> accountSites(Context context) {
        List<Site> flat = new ArrayList<Site>();
        for (Section section : allSections(context)) {
            for (Site site : section.sites) {
                if (accountSite(section, site)) {
                    flat.add(site);
                }
            }
        }
        return flat;
    }

    static int totalSites(Context context, boolean includeNsfw) {
        return allSites(context, includeNsfw).size();
    }

    /** Parses the catalogue on a background thread so the first Home frame does not wait. */
    static void warm(final Context context) {
        final Context app = context.getApplicationContext();
        Bg.io(new Runnable() {
            @Override
            public void run() {
                allSections(app);
                sections(app, false);
            }
        });
    }

    static Section byId(Context context, String id, boolean includeNsfw) {
        for (Section section : sections(context, includeNsfw)) {
            if (section.id.equals(id)) {
                return section;
            }
        }
        return null;
    }

    static Section byId(Context context, String id) {
        return byId(context, id, true);
    }

    static List<Site> search(Context context, String query, boolean includeNsfw) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.US);
        List<Site> results = new ArrayList<Site>();
        if (needle.length() == 0) {
            return results;
        }
        final Map<Site, Integer> score = new HashMap<Site, Integer>();
        for (Site site : allSites(context, includeNsfw)) {
            int value = score(site, needle);
            if (value >= 0) {
                results.add(site);
                score.put(site, value);
            }
        }
        // An exact name beats a name that starts with the query, which beats a domain match,
        // which beats the same text somewhere in the tags or the section title.
        Collections.sort(results, new Comparator<Site>() {
            @Override
            public int compare(Site a, Site b) {
                return Integer.compare(score.get(a), score.get(b));
            }
        });
        return results;
    }

    /** How well a site answers the query, lowest first, or -1 when it does not answer it. */
    private static int score(Site site, String needle) {
        String name = site.name.toLowerCase(Locale.US);
        if (name.equals(needle)) {
            return 0;
        }
        if (name.startsWith(needle)) {
            return 1;
        }
        String domain = site.domain().toLowerCase(Locale.US);
        if (domain.equals(needle) || domain.startsWith(needle + ".")) {
            return 2;
        }
        if (name.contains(needle)) {
            return 3;
        }
        if (domain.contains(needle)) {
            return 4;
        }
        if (site.tags.toLowerCase(Locale.US).contains(needle)) {
            return 5;
        }
        if (site.sectionTitle.toLowerCase(Locale.US).contains(needle)) {
            return 6;
        }
        return -1;
    }

    private static List<Section> parse(Context context) {
        List<Section> sections = new ArrayList<Section>();
        try {
            InputStream input = context.getAssets().open("sites.json");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = input.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            input.close();
            JSONObject root = new JSONObject(new String(buffer.toByteArray(), "UTF-8"));
            JSONArray sectionArray = root.getJSONArray("sections");
            for (int i = 0; i < sectionArray.length(); i++) {
                JSONObject entry = sectionArray.getJSONObject(i);
                Section section = new Section(entry.getString("id"), entry.getString("title"),
                        entry.optString("short", entry.getString("title")),
                        entry.optBoolean("nsfw", false));
                JSONArray siteArray = entry.getJSONArray("sites");
                for (int j = 0; j < siteArray.length(); j++) {
                    JSONObject site = siteArray.getJSONObject(j);
                    section.sites.add(new Site(
                            site.optString("name"),
                            site.optString("url"),
                            site.optString("slug"),
                            site.optString("icon"),
                            site.optString("tags"),
                            site.optString("group", ""),
                            site.optInt("rank", j + 1),
                            section.title,
                            section.nsfw || site.optInt("nsfw", 0) != 0
                                    || site.optBoolean("nsfw", false),
                            site.optBoolean("photo", false)
                                    || site.optInt("photo", 0) != 0));
                }
                sections.add(section);
            }
        } catch (Exception e) {
            // An empty catalog still leaves the app usable as a plain in-app browser.
            sections.clear();
        }
        return sections;
    }

    /** A short health report of the site catalog: counts and simple data checks. */
    static String audit(Context context) {
        List<Section> all = allSections(context);
        List<Site> sites = flatten(all);
        int bad = 0;
        int http = 0;
        int repeated = 0;
        Set<String> seen = new HashSet<String>();
        for (Site site : sites) {
            if (site.name == null || site.name.trim().length() == 0
                    || site.url == null || site.url.length() == 0) {
                bad++;
            }
            if (site.url != null && !site.url.startsWith("https://")) {
                http++;
            }
            if (site.url != null && !seen.add(site.url)) {
                repeated++;
            }
        }
        StringBuilder out = new StringBuilder();
        out.append("Sections: ").append(all.size()).append('\n');
        out.append("Sites: ").append(sites.size()).append('\n');
        out.append("Account sites: ").append(accountSites(context).size()).append('\n');
        out.append("Logo sites: ").append(logoSites(context, true).size()).append('\n');
        out.append("Missing name or url: ").append(bad).append('\n');
        out.append("Not https: ").append(http).append('\n');
        out.append("Repeated urls: ").append(repeated).append('\n');
        return out.toString();
    }
}