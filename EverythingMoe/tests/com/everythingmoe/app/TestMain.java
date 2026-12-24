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
