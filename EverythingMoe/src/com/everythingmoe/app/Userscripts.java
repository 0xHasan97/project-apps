package com.everythingmoe.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Tampermonkey style userscripts: the ==UserScript== header is parsed for @match,
 * @exclude, @require and @run-at, and the body runs with a small GM_* API on top of
 * localStorage so values survive between pages.
 */
final class Userscripts {

    private static final String FILE_NAME = "userscripts.json";

    static final class Script {
        String id = "";
        String name = "Untitled script";
        String version = "";
        String description = "";
        String source = "";
        String runAt = "document-idle";
        String code = "";
        List<String> matches = new ArrayList<String>();
        List<String> excludes = new ArrayList<String>();
        List<String> requires = new ArrayList<String>();
        /** Downloaded @require code, in header order; empty for built-in scripts. */
        List<String> requireCodes = new ArrayList<String>();
        boolean enabled = true;
        /** Bundled with the app: kept up to date from Greasy Fork. */
        boolean builtin = false;
        /** Runs on 18+ pages, so the extensions list paints it red. */
        boolean adult = false;
        /** The reader allowed an unpinned @require for this script only. */
        boolean allowUnpinned = false;
        String updateUrl = "";
        /** Sites (host names) where this script stays off while it is enabled. */
        final List<String> offSites = new ArrayList<String>();

        String matchSummary() {
            if (matches.isEmpty()) {
                return "all sites";
            }
            StringBuilder summary = new StringBuilder();
            int limit = Math.min(2, matches.size());
            for (int i = 0; i < limit; i++) {
                if (summary.length() > 0) {
                    summary.append(", ");
                }
                summary.append(shortPattern(matches.get(i)));
            }
            if (matches.size() > limit) {
                summary.append(" +").append(matches.size() - limit);
            }
            return summary.toString();
        }

        private static String shortPattern(String pattern) {
            String value = pattern.replace("://", " ").replace("/*", "").trim();
            return value.length() == 0 ? pattern : value;
        }

        JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("id", id);
            json.put("name", name);
            json.put("version", version);
            json.put("description", description);
            json.put("source", source);
            json.put("runAt", runAt);
            json.put("code", code);
            json.put("enabled", enabled);
            json.put("builtin", builtin);
            json.put("adult", adult);
            json.put("allowUnpinned", allowUnpinned);
            json.put("updateUrl", updateUrl);
            json.put("matches", new JSONArray(matches));
            json.put("excludes", new JSONArray(excludes));
            json.put("requires", new JSONArray(requires));
            json.put("requireCodes", new JSONArray(requireCodes));
            json.put("offSites", new JSONArray(offSites));
            return json;
        }

        static Script fromJson(JSONObject json) {
            Script script = new Script();
            script.id = json.optString("id");
            script.name = json.optString("name", "Untitled script");
            script.version = json.optString("version", "");
            script.description = json.optString("description", "");
            script.source = json.optString("source", "");
            script.runAt = json.optString("runAt", "document-idle");
            script.code = json.optString("code", "");
            script.enabled = json.optBoolean("enabled", true);
            script.builtin = json.optBoolean("builtin", false);
            script.adult = json.optBoolean("adult", false);
            script.allowUnpinned = json.optBoolean("allowUnpinned", false);
            script.updateUrl = json.optString("updateUrl", "");
            readList(json.optJSONArray("matches"), script.matches);
            readList(json.optJSONArray("excludes"), script.excludes);
            readList(json.optJSONArray("requires"), script.requires);
            readList(json.optJSONArray("requireCodes"), script.requireCodes);
            readList(json.optJSONArray("offSites"), script.offSites);
            return script;
        }

        private static void readList(JSONArray array, List<String> target) {
            if (array == null) {
                return;
            }
            for (int i = 0; i < array.length(); i++) {
                target.add(array.optString(i));
            }
        }
    }

    private Userscripts() {
    }

    private static File store(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }

    static List<Script> load(Context context) {
        List<Script> scripts = new ArrayList<Script>();
        File file = store(context);
        if (!file.exists()) {
            return scripts;
        }
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            StringBuilder raw = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                raw.append(line);
            }
            JSONArray array = new JSONArray(raw.toString());
            for (int i = 0; i < array.length(); i++) {
                scripts.add(Script.fromJson(array.getJSONObject(i)));
            }
        } catch (Exception ignored) {
            // a corrupt store is treated as empty rather than breaking the app
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (Exception ignored) {
                }
            }
        }
        return scripts;
    }

    static void store(Context context, List<Script> scripts) {
        JSONArray array = new JSONArray();
        for (Script script : scripts) {
            try {
                array.put(script.toJson());
            } catch (Exception ignored) {
            }
        }
        OutputStreamWriter writer = null;
        try {
            writer = new OutputStreamWriter(new FileOutputStream(store(context)), "UTF-8");
            writer.write(array.toString());
        } catch (Exception ignored) {
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    static Script parse(String code, String source) {
        Script script = new Script();
        script.code = code == null ? "" : code;
        script.source = source == null ? "" : source;
        script.id = Long.toHexString(System.currentTimeMillis())
                + Integer.toHexString(script.code.hashCode());
        boolean inHeader = false;
        for (String rawLine : script.code.split("\n")) {
            String line = rawLine.trim();
            if (line.startsWith("// ==UserScript==")) {
                inHeader = true;
                continue;
            }
            if (line.startsWith("// ==/UserScript==")) {
                break;
            }
            if (!inHeader || !line.startsWith("//")) {
                continue;
            }
            String body = line.substring(2).trim();
            if (!body.startsWith("@")) {
                continue;
            }
            String[] parts = body.substring(1).split("\\s+", 2);
            String key = parts[0].toLowerCase();
            String value = parts.length > 1 ? parts[1].trim() : "";
            if (key.equals("name")) {
                script.name = value;
            } else if (key.equals("version")) {
                script.version = value;
            } else if (key.equals("description")) {
                script.description = value;
            } else if (key.equals("match") || key.equals("include")) {
                script.matches.add(value);
            } else if (key.equals("exclude")) {
                script.excludes.add(value);
            } else if (key.equals("require")) {
                script.requires.add(value);
            } else if (key.equals("run-at")) {
                script.runAt = value;
            } else if (key.equals("adult") || key.equals("nsfw") || key.equals("mature")
                    || key.equals("18plus")) {
                String flag = value.toLowerCase(Locale.US);
                script.adult = flag.length() == 0 || flag.equals("true") || flag.equals("1")
                        || flag.equals("yes") || flag.equals("on");
            }
        }
        if (script.name == null || script.name.trim().length() == 0) {
            script.name = "Untitled script";
        }
        if (script.matches.isEmpty()) {
            script.matches.add("*://*/*");
        }
        return script;
    }

    /**
     * Hosts whose scripts are 18+ by nature. A script can also say so in its
     * header with @adult, @nsfw, @mature or @18plus.
     */
    private static final String[] ADULT_HOSTS = {
            "nhentai.net", "e-hentai.org", "exhentai.org", "hitomi.la", "hanime.tv",
            "hentaigasm.com", "redgifs.com", "pornhub.com", "xvideos.com", "xnxx.com",
            "spankbang.com", "onlyfans.com", "fansly.com", "rule34.xxx", "gelbooru.com",
            "danbooru.donmai.us", "e621.net", "motherless.com", "thisvid.com"
    };

    static boolean adult(Script script) {
        if (script == null) {
            return false;
        }
        if (script.adult) {
            return true;
        }
        for (String pattern : script.matches) {
            if (pattern == null) {
                continue;
            }
            String lower = pattern.toLowerCase(Locale.US);
            for (String host : ADULT_HOSTS) {
                if (lower.contains(host)) {
                    return true;
                }
            }
        }
        return false;
    }

    interface Fetcher {
        String fetch(String address);
    }

    /**
     * Downloads each @require once. Some hosts serve JavaScript as text/plain with
     * nosniff, which a script tag refuses to execute, so the code is stored and inlined.
     */
    /** Library hosts a @require line is allowed to pull code from. */
    private static final String[] REQUIRE_HOSTS = {
            "unpkg.com", "cdn.jsdelivr.net", "cdnjs.cloudflare.com", "code.jquery.com",
            "greasyfork.org", "greasemonkey.github.io"
    };

    static String allowedRequireUrl(String address) {
        if (address == null) {
            return null;
        }
        String raw = address.trim();
        int hash = raw.indexOf('#');
        if (hash >= 0) {
            raw = raw.substring(0, hash);
        }
        try {
            java.net.URL url = new java.net.URL(raw);
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo() != null) {
                return null;
            }
            String host = url.getHost();
            if (host == null) {
                return null;
            }
            host = host.toLowerCase(Locale.US);
            for (String allowed : REQUIRE_HOSTS) {
                if (host.equals(allowed)) {
                    return raw;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static boolean verifyRequireDigest(String address, String code) {
        int hash = address == null ? -1 : address.indexOf('#');
        if (hash < 0 || hash == address.length() - 1) {
            // No pin in the @require line: the file is blocked unless the reader allows it.
            return false;
        }
        String fragment = address.substring(hash + 1);
        String algorithm = null;
        String expected = null;
        if (fragment.startsWith("sha512-")) {
            algorithm = "SHA-512";
            expected = fragment.substring(7);
        } else if (fragment.startsWith("sha384-")) {
            algorithm = "SHA-384";
            expected = fragment.substring(7);
        } else if (fragment.startsWith("sha256-")) {
            algorithm = "SHA-256";
            expected = fragment.substring(7);
        }
        if (algorithm == null || expected == null || expected.length() == 0) {
            return false;
        }
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance(algorithm);
            byte[] out = digest.digest(code.getBytes("UTF-8"));
            String actual = android.util.Base64.encodeToString(out,
                    android.util.Base64.NO_WRAP);
            if (actual.equals(expected)) {
                return true;
            }
            try {
                return actual.equals(java.net.URLDecoder.decode(expected, "UTF-8"));
            } catch (Exception ignored) {
                return false;
            }
        } catch (Exception e) {
            return false;
        }
    }

    static String resolveRequires(Script script, Fetcher fetcher) {
        script.requireCodes.clear();
        for (String address : script.requires) {
            String safe = allowedRequireUrl(address);
            if (safe == null) {
                script.requireCodes.clear();
                return address;
            }
            String code = fetcher == null ? null : fetcher.fetch(safe);
            if (code == null || code.trim().length() == 0
                    || (!script.allowUnpinned && !verifyRequireDigest(address, code))) {
                script.requireCodes.clear();
                return address;
            }
            script.requireCodes.add(code);
        }
        return null;
    }

    static boolean matches(Script script, String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            return false;
        }
        for (String pattern : script.excludes) {
            if (matchesPattern(pattern, url)) {
                return false;
            }
        }
        if (script.matches.isEmpty()) {
            return true;
        }
        for (String pattern : script.matches) {
            if (matchesPattern(pattern, url)) {
                return true;
            }
        }
        return false;
    }

    static boolean matchesPattern(String pattern, String url) {
        if (pattern == null || pattern.length() == 0) {
            return false;
        }
        try {
            String regex = regexBody(pattern);
            if (regex != null) {
                return Pattern.compile(regex).matcher(url).find();
            }
            return Pattern.compile(toRegex(pattern)).matcher(url).matches();
        } catch (Exception ignored) {
            return false;
        }
    }

    /** `/^https?:\\/\\/example\\.com\\//i` style include and exclude lines. */
    private static String regexBody(String pattern) {
        if (pattern.length() < 3 || pattern.charAt(0) != '/') {
            return null;
        }
        int end = pattern.lastIndexOf('/');
        if (end <= 0) {
            return null;
        }
        String body = pattern.substring(1, end);
        for (int i = end + 1; i < pattern.length(); i++) {
            char flag = pattern.charAt(i);
            if (flag == 'i') {
                body = "(?i)" + body;
            } else if (flag != 'm' && flag != 's' && flag != 'u') {
                return null;
            }
        }
        return body;
    }

    private static String toRegex(String pattern) {
        String value = pattern.replace("://*.", "://\u0001");
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch == '\u0001') {
                regex.append("([a-z0-9-]+\\.)*");
            } else if (ch == '*') {
                regex.append(".*");
            } else if (ch == '?') {
                regex.append(".");
            } else if ("\\.[]{}()+^$|".indexOf(ch) >= 0) {
                regex.append('\\').append(ch);
            } else {
                regex.append(ch);
            }
        }
        regex.append("$");
        return regex.toString();
    }

    /** Host of a page address, lower case, without a leading www. */
    static String hostOf(String url) {
        if (url == null) {
            return "";
        }
        try {
            String host = new java.net.URL(url).getHost();
            if (host == null) {
                return "";
            }
            host = host.toLowerCase(Locale.US);
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (Exception e) {
            return "";
        }
    }

    /** True when this script was turned off for the page's site. */
    static boolean offOnSite(Script script, String url) {
        if (script == null || script.offSites.isEmpty()) {
            return false;
        }
        String host = hostOf(url);
        if (host.length() == 0) {
            return false;
        }
        for (String off : script.offSites) {
            if (host.equals(off) || host.endsWith("." + off)) {
                return true;
            }
        }
        return false;
    }

    /** Turns one script off or on for one site; returns the host name saved. */
    static String setOffOnSite(Context context, String scriptId, String host, boolean off) {
        if (scriptId == null || host == null) {
            return "";
        }
        String clean = host.trim().toLowerCase(Locale.US);
        if (clean.startsWith("http://") || clean.startsWith("https://")) {
            clean = hostOf(clean);
        }
        if (clean.startsWith("www.")) {
            clean = clean.substring(4);
        }
        if (clean.length() == 0) {
            return "";
        }
        List<Script> scripts = load(context);
        for (Script script : scripts) {
            if (!script.id.equals(scriptId)) {
                continue;
            }
            if (off) {
                if (!script.offSites.contains(clean)) {
                    script.offSites.add(clean);
                }
            } else {
                script.offSites.remove(clean);
                for (int i = script.offSites.size() - 1; i >= 0; i--) {
                    if (script.offSites.get(i).endsWith("." + clean)) {
                        script.offSites.remove(i);
                    }
                }
            }
            store(context, scripts);
            return clean;
        }
        return "";
    }

    /** True when any script, enabled or not, matches this page. */
    static boolean hasAnyFor(Context context, String url) {
        if (url == null) {
            return false;
        }
        for (Script script : load(context)) {
            if (matches(script, url)) {
                return true;
            }
        }
        return false;
    }

    /** One snippet per matching script, so a broken script cannot stop the others. */
    static boolean hasScriptFor(Context context, String url) {
        if (!Extras.scriptsEnabled(context) || url == null) {
            return false;
        }
        for (Script script : load(context)) {
            if (script.enabled && matches(script, url) && !offOnSite(script, url)) {
                return true;
            }
        }
        return false;
    }

    static List<String> pageScripts(Context context, String url) {
        List<Script> scripts = load(context);
        List<String> snippets = new ArrayList<String>();
        for (Script script : scripts) {
            if (!script.enabled || !matches(script, url) || offOnSite(script, url)) {
                continue;
            }
            snippets.add(buildScript(script));
        }
        return snippets;
    }

    private static String buildScript(Script script) {
        StringBuilder js = new StringBuilder();
        js.append("(function(){\n");
        js.append("var EM_ID=").append(quote(script.id)).append(";\n");
        js.append("var EM_KEY='em_gm_'+EM_ID+'_';\n");
        js.append("var EM_STORE={get:function(k,d){try{var v=localStorage.getItem(EM_KEY+k);")
.append("return v===null?d:JSON.parse(v);}catch(e){return d;}},");
        js.append("set:function(k,v){try{localStorage.setItem(EM_KEY+k,JSON.stringify(v));}catch(e){}},");
        js.append("del:function(k){try{localStorage.removeItem(EM_KEY+k);}catch(e){}},");
        js.append("list:function(){var out=[];try{for(var i=0;i<localStorage.length;i++){")
.append("var key=localStorage.key(i);if(key&&key.indexOf(EM_KEY)===0)out.push(key.substring(EM_KEY.length));}}catch(e){}return out;}};\n");
        js.append("var GM_info={script:{name:").append(quote(script.name))
.append(",version:").append(quote(script.version)).append("},scriptHandler:'EverythingMoe'};\n");
        js.append("function GM_addStyle(css){var s=document.createElement('style');s.textContent=css;")
.append("(document.head||document.documentElement).appendChild(s);return s;}\n");
        js.append("function GM_addElement(tag,attrs){var el=document.createElement(tag);")
.append("if(attrs){for(var k in attrs){if(k==='textContent')el.textContent=attrs[k];else el.setAttribute(k,attrs[k]);}}")
.append("(document.head||document.documentElement).appendChild(el);return el;}\n");
        js.append("function GM_openInTab(url){try{window.open(url,'_blank');}catch(e){}}\n");
        js.append("function GM_notification(d){try{console.log('[userscript] '+(d&&d.text?d.text:d));}catch(e){}}\n");
        js.append("function GM_setClipboard(v){var t=String(v);try{if(navigator.clipboard&&navigator.clipboard.writeText){navigator.clipboard.writeText(t);return;}}catch(e){}")
                .append("try{var a=document.createElement('textarea');a.value=t;a.setAttribute('readonly','');a.style.position='fixed';a.style.opacity='0';")
                .append("(document.body||document.documentElement).appendChild(a);a.select();document.execCommand('copy');a.remove();}catch(e){}}\n");
        js.append("var EM_MENU_ID=0;function GM_registerMenuCommand(n,f){EM_MENU_ID++;return EM_MENU_ID;}\n");
        js.append("function GM_unregisterMenuCommand(id){}\n");
        js.append("function EM_cookieList(d,cb){try{var want=d&&d.name?String(d.name):'';var out=[];")
                .append("var raw=document.cookie?document.cookie.split(';'):[];for(var i=0;i<raw.length;i++){var part=raw[i];var eq=part.indexOf('=');")
                .append("var name=(eq<0?part:part.substring(0,eq)).trim();var value=eq<0?'':part.substring(eq+1);if(!name)continue;")
                .append("if(want&&name!==want)continue;out.push({name:name,value:value,domain:location.hostname,path:'/',hostOnly:false,session:true,secure:location.protocol==='https:'});}")
                .append("setTimeout(function(){if(cb)cb(out);},0);}catch(e){setTimeout(function(){if(cb)cb([],e);},0);}}\n");
        js.append("function EM_cookieSet(d,cb){try{var c=d||{};var s=String(c.name||'')+'='+String(c.value==null?'':c.value);")
                .append("s+='; path='+(c.path||'/');if(c.domain)s+='; domain='+String(c.domain).replace(/^\\./,'');")
                .append("if(c.secure)s+='; secure';if(c.sameSite)s+='; samesite='+String(c.sameSite).toLowerCase();")
                .append("if(c.expirationDate)s+='; expires='+new Date(c.expirationDate*1000).toUTCString();document.cookie=s;")
                .append("setTimeout(function(){if(cb)cb();},0);}catch(e){setTimeout(function(){if(cb)cb(e);},0);}}\n");
        js.append("function EM_cookieDelete(d,cb){var c=d||{};var copy={};for(var k in c)copy[k]=c[k];copy.expirationDate=1;EM_cookieSet(copy,cb);}\n");
        js.append("var GM_cookie={list:EM_cookieList,set:EM_cookieSet,\"delete\":EM_cookieDelete};\n");
        js.append("function GM_xmlhttpRequest(d){try{fetch(d.url,{method:d.method||'GET',headers:d.headers,body:d.data,credentials:'include'})")
.append(".then(function(r){var rt=d.responseType==='arraybuffer'?'arraybuffer':(d.responseType==='blob'?'blob':'text');")
.append("return r[rt]().then(function(b){var res={status:r.status,statusText:r.statusText,response:b,")
.append("responseText:rt==='text'?b:'',finalUrl:r.url,responseHeaders:''};if(d.onload)d.onload(res);});})")
.append(".catch(function(e){if(d.onerror)d.onerror(e);});}catch(e){if(d.onerror)d.onerror(e);}}\n");
        js.append("function GM_download(details){var url=typeof details==='string'?details:(details&&details.url)||'';")
.append("var name=details&&typeof details!=='string'&&details.name?String(details.name):'';")
.append("function ok(){try{if(details&&details.onload)details.onload({});}catch(e){}}")
.append("function bad(e){try{if(details&&details.onerror)details.onerror(e);}catch(ignored){}}")
.append("try{var a=document.createElement('a');a.href=url;a.download=name;a.rel='noopener';")
.append("(document.body||document.documentElement).appendChild(a);a.click();a.remove();setTimeout(ok,60);return {abort:function(){}};}")
.append("catch(e){bad(e);}return {abort:function(){}};}\n");
        js.append("var GM_setValue=EM_STORE.set,GM_getValue=EM_STORE.get,GM_deleteValue=EM_STORE.del,")
.append("GM_listValues=EM_STORE.list;\n");
        js.append("var GM_log=function(){try{console.log.apply(console,arguments);}catch(e){}};\n");
        js.append("try{window.GM_setValue=GM_setValue;window.GM_getValue=GM_getValue;")
.append("window.GM_deleteValue=GM_deleteValue;window.GM_listValues=GM_listValues;")
.append("window.GM_addStyle=GM_addStyle;window.GM_addElement=GM_addElement;window.GM_log=GM_log;")
                .append("window.GM_info=GM_info;window.GM_openInTab=GM_openInTab;window.GM_notification=GM_notification;")
                .append("window.GM_setClipboard=GM_setClipboard;window.GM_registerMenuCommand=GM_registerMenuCommand;")
                .append("window.GM_unregisterMenuCommand=GM_unregisterMenuCommand;window.GM_cookie=GM_cookie;")
                .append("window.GM_xmlhttpRequest=GM_xmlhttpRequest;window.GM_download=GM_download;window.unsafeWindow=window;")
.append("window.GM={info:GM_info,setValue:GM_setValue,getValue:GM_getValue,deleteValue:GM_deleteValue,")
.append("listValues:GM_listValues,addStyle:GM_addStyle,addElement:GM_addElement,log:GM_log,")
                .append("openInTab:GM_openInTab,notification:GM_notification,setClipboard:GM_setClipboard,")
                .append("registerMenuCommand:GM_registerMenuCommand,unregisterMenuCommand:GM_unregisterMenuCommand,")
                .append("cookie:GM_cookie,xmlHttpRequest:GM_xmlhttpRequest,download:GM_download,")
.append("unsafeWindow:window};}catch(e){}\n");
        js.append("function EM_run(){\ntry{\n").append(script.code).append("\n}catch(e){try{console.error('[userscript '")
.append("+EM_ID+'] '+e);}catch(ignored){}}}\n");
        boolean inlined = !script.requires.isEmpty()
                && script.requireCodes.size() == script.requires.size();
        if (inlined) {
            for (String required : script.requireCodes) {
                js.append(required).append('\n');
            }
            if (script.runAt != null && script.runAt.contains("start")) {
                js.append("EM_run();\n");
            } else {
                js.append("if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',EM_run);}else{EM_run();}\n");
            }
        } else {
            List<String> sriChecked = new ArrayList<String>();
            for (String address : script.requires) {
                String safe = allowedRequireUrl(address);
                if (safe != null) {
                    sriChecked.add(address);
                }
            }
            js.append("var EM_requires=").append(stringArray(sriChecked)).append(";\n");
            js.append("(function next(i){if(i>=EM_requires.length){");
            if (script.runAt != null && script.runAt.contains("start")) {
                js.append("EM_run();");
            } else {
                js.append("if(document.readyState==='loading'){document.addEventListener('DOMContentLoaded',EM_run);}else{EM_run();}");
            }
            js.append("return;}var s=document.createElement('script');s.src=EM_requires[i];s.async=false;")
                    .append("s.onload=s.onerror=function(){next(i+1);};(document.head||document.documentElement).appendChild(s);})(0);\n");
        }
        js.append("})();");
        return js.toString();
    }

    private static String stringArray(List<String> values) {
        StringBuilder array = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                array.append(',');
            }
            array.append(quote(values.get(i)));
        }
        return array.append(']').toString();
    }

    private static String quote(String value) {
        String text = value == null ? "" : value;
        StringBuilder out = new StringBuilder(text.length() + 16);
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '"') {
                out.append("\\\"");
            } else if (ch == '\\') {
                out.append("\\\\");
            } else if (ch == '\n') {
                out.append("\\n");
            } else if (ch == '\r') {
                out.append("\\r");
            } else if (ch == '\t') {
                out.append("\\t");
            } else if (ch == '\u2028') {
                out.append("\\u2028");
            } else if (ch == '\u2029') {
                out.append("\\u2029");
            } else if (ch < 0x20) {
                out.append(String.format("\\u%04x", (int) ch));
            } else {
                out.append(ch);
            }
        }
        out.append('"');
        return out.toString();
    }
}
