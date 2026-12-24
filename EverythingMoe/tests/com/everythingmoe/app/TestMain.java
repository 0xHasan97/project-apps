package com.everythingmoe.app;

import java.io.File;
import java.io.FileOutputStream;

/** Plain-Java tests for the helpers split out of MyFilesActivity. No Android needed. */
public final class TestMain {

    private static int passed = 0;
    private static int failed = 0;

    private TestMain() {
    }

    private static void check(boolean ok, String name) {
        if (ok) {
            passed++;
            System.out.println("ok   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }

    public static void main(String[] args) throws Exception {
        check(MyFilesUtil.isInside(new File("/a/b/c"), new File("/a/b")), "isInside child");
        check(!MyFilesUtil.isInside(new File("/a/bc"), new File("/a/b")), "isInside sibling prefix");
        check(MyFilesUtil.isInside(new File("/a/b"), new File("/a/b")), "isInside same path");

        check(MyFilesUtil.isImageName("photo.JPG") && !MyFilesUtil.isImageName("notes.txt"),
                "isImageName");
        check(MyFilesUtil.isDocName("report.pdf") && MyFilesUtil.isDocName("a.CSV")
                && !MyFilesUtil.isDocName("x.mp4"), "isDocName");
        check(MyFilesUtil.isArchiveName("pack.zip", "")
                && MyFilesUtil.isArchiveName("x", "application/x-7z")
                && !MyFilesUtil.isArchiveName("a.txt", "text/plain"), "isArchiveName");

        check(MyFilesUtil.compareBy(2, "b", 0, 0, "a", 0, 0) > 0, "compareBy name");
        check(MyFilesUtil.compareBy(0, "a", 10, 0, "b", 20, 0) < 0, "compareBy date");
        check(MyFilesUtil.compareBy(1, "a", 0, 5, "b", 0, 9) < 0, "compareBy size");
        check(MyFilesUtil.compareBy(3, "a.pdf", 0, 0, "b.txt", 0, 0) < 0, "compareBy type");

        check("0 GB".equals(MyFilesUtil.usedSize(0)), "usedSize zero");
        check("1.5 GB".equals(MyFilesUtil.usedSize(1500000000L)), "usedSize GB");
        check(MyFilesUtil.nominalBytes(64000000000L) == 64000000000L, "nominalBytes 64 GB");
        check("64 GB".equals(MyFilesUtil.totalSize(64000000000L)), "totalSize 64 GB");
        check(MyFilesUtil.effectiveTotal(64000000000L, 64000000000L) == 64000000000L,
                "effectiveTotal full size");
        check(MyFilesUtil.effectiveTotal(31000000000L, 32000000000L) == 31000000000L,
                "effectiveTotal small card");
        check("No storage found".equals(MyFilesUtil.freeLine(0, 0)), "freeLine no storage");
        check(MyFilesUtil.freeLine(32000000000L, 64000000000L).endsWith("free of 64 GB"),
                "freeLine text");
        check("Today".equals(MyFilesUtil.dayGroup(System.currentTimeMillis())), "dayGroup today");
        check(MyFilesUtil.monthDay(0).isEmpty()
                && !MyFilesUtil.monthDay(System.currentTimeMillis()).isEmpty(), "monthDay");

        check("YWJj".equals(RequireDigest.base64("abc".getBytes("UTF-8"))), "base64 encodes abc");
        String sha256 = "ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=";
        String sha384 = "ywB1P0WjXou1oD1pmsZQBycsMqsO3tFjGotgWkP/W+2AhgcroefMI1i67KE0yCWn";
        String sha512 = "3a81oZNherrMQXNJriBBMRLm+k6JqX6iCp7u5ktV05ohkpkqJ0/BqDa6PCOj/uu9RU1EI2Q86A4qmslPpUyknw==";
        check(RequireDigest.verify("https://x.test/a.js#sha256-" + sha256, "abc"),
                "verify accepts a sha256 pin");
        check(RequireDigest.verify("https://x.test/a.js#sha384-" + sha384, "abc"),
                "verify accepts a sha384 pin");
        check(RequireDigest.verify("https://x.test/a.js#sha512-" + sha512, "abc"),
                "verify accepts a sha512 pin");
        check(!RequireDigest.verify("https://x.test/a.js#sha256-" + sha256, "abd"),
                "verify rejects a wrong digest");
        check(!RequireDigest.verify("https://x.test/a.js", "abc"),
                "verify rejects a missing pin");
        check(!RequireDigest.verify("https://x.test/a.js#md5-abc", "abc"),
                "verify rejects an unknown algorithm");
        check(RequireDigest.verify("https://x.test/a.js#sha256-"
                        + sha256.replace("+", "%2B").replace("=", "%3D"), "abc"),
                "verify accepts a URL-encoded digest");

        check(UpdateNotes.clean(null).length() == 0, "clean handles null notes");
        check(UpdateNotes.clean("  a  \r\n\r\n  b <!-- hidden -->\n").equals("a\nb"),
                "clean tidies lines and drops comments");
        StringBuilder longNotes = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            longNotes.append("line ").append(i).append('\n');
        }
        String capped = UpdateNotes.clean(longNotes.toString());
        check(capped.length() <= UpdateNotes.MAX_CHARS + 3 && capped.endsWith("\u2026"),
                "clean caps long notes");
        check(UpdateNotes.sameVersion("v1.184", "1.184") && !UpdateNotes.sameVersion("1.184", "1.183"),
                "sameVersion compares the tag with versionName");
        check(!UpdateNotes.sameVersion("", "") && !UpdateNotes.sameVersion("v", ""),
                "sameVersion rejects an empty version");

        check(CsvTable.isTable("rates.csv") && CsvTable.isTable("data.TSV")
                && !CsvTable.isTable("notes.txt") && CsvTable.delimiter("a.csv") == ','
                && CsvTable.delimiter("a.tsv") == '\t', "CsvTable spots CSV and TSV files");
        java.util.List<java.util.List<String>> csv =
                CsvTable.parse("name,note\r\nAnn,\"a, b\"\r\nBob,\"say \"\"hi\"\"\"\r\n", ',');
        check(csv.size() == 3 && csv.get(0).size() == 2 && "Ann".equals(csv.get(1).get(0))
                && "a, b".equals(csv.get(1).get(1)) && "say \"hi\"".equals(csv.get(2).get(1)),
                "CsvTable parses quoted fields and CRLF");
        java.util.List<java.util.List<String>> tsv =
                CsvTable.parse("a\tb\n\"line1\nline2\"\tc\n", '\t');
        check(tsv.size() == 2 && "line1\nline2".equals(tsv.get(1).get(0))
                && "c".equals(tsv.get(1).get(1)), "CsvTable keeps tabs and quoted newlines");
        check(CsvTable.join(CsvTable.parse("a,b\n1,\"x,y\"\n", ','), ',').equals("a,b\n1,\"x,y\""),
                "CsvTable joins with quotes only where needed");
        check(CsvTable.parse("", ',').isEmpty() && CsvTable.join(new java.util.ArrayList<java.util.List<String>>(), ',').isEmpty(),
                "CsvTable handles an empty file");

        File dir = new File(System.getProperty("java.io.tmpdir"), "em-test-" + System.nanoTime());
        dir.mkdirs();
        File existing = new File(dir, "note.txt");
        FileOutputStream out = new FileOutputStream(existing);
        out.write(1);
        out.close();
        check("note (1).txt".equals(MyFilesUtil.uniqueTarget(dir, "note.txt").getName()),
                "uniqueTarget adds (1)");
        check("fresh.txt".equals(MyFilesUtil.uniqueTarget(dir, "fresh.txt").getName()),
                "uniqueTarget keeps a free name");
        check("b_bad_name.txt".equals(MyFilesUtil.uniqueTarget(dir, "a/b:bad?name.txt").getName()),
                "uniqueTarget sanitises the name");
        existing.delete();
        dir.delete();

        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
