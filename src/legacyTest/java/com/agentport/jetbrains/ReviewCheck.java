package com.agentport.jetbrains;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static com.agentport.jetbrains.AcpClient.obj;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Pure Java review tests. Failing assertions make the build fail, including without -ea. */
final class ReviewCheck {
    private static void test(String id, boolean ok, String result) {
        if (!ok) throw new AssertionError(id + " failed");
        System.out.println("PASS " + id + " " + result);
    }

    interface Operation { void run() throws IOException; }
    private static void denied(String id, String fragment, Operation op) throws IOException {
        try { op.run(); }
        catch (IOException failure) {
            test(id, failure.getMessage().contains(fragment), failure.getMessage());
            return;
        }
        throw new AssertionError(id + " unexpectedly allowed");
    }

    static JsonObject tool(String path, String oldText, String newText) {
        JsonArray content = new JsonArray();
        content.add(obj("type", "content", "content", obj("type", "text", "text", "reason")));
        content.add(obj("type", "diff", "path", path, "oldText", oldText, "newText", newText));
        return obj("title", "edit preview", "content", content);
    }

    private static ReviewChange change(String path, String before, String after) {
        return ReviewChange.parse(tool(path, before, after)).changes.get(0);
    }

    static void run(Path root) throws Exception {
        JsonObject message = tool("电台.java", "a\r\n", "b\r\n");
        JsonArray data = message.getAsJsonArray("content");
        data.add(obj("type", "diff", "path", "new.txt", "oldText", JsonNull.INSTANCE, "newText", "ok"));
        ReviewChange.Batch batch = ReviewChange.parse(message);
        test("D01", batch.changes.size() == 2 && batch.changes.get(0).before.equals("a\n")
                && batch.changes.get(1).added && batch.skipped == 0, "2 text snapshots, CRLF normalized, new file marked");
        data.add(obj("type", "diff", "path", "broken"));
        data.add(obj("type", "diff", "path", "binary", "newText", "a\0b"));
        data.add(obj("type", "diff", "path", "big", "newText", "x".repeat(ReviewChange.MAX_TEXT + 1)));
        data.add(obj("type", "diff", "path", "a\nb", "newText", "x"));
        test("D02", ReviewChange.parse(message).skipped == 4, "4 malformed/unsafe snapshots skipped");
        String left = "header\n旧值\nmiddle\nremove\ntail\n";
        String right = "header\n新值\nmiddle\ntail\nadded\n";
        LineEdits edits = new LineEdits(left, right);
        test("D03", edits.blocks.size() == 3 && edits.result().equals(right), "3 blocks, all accepted");
        edits.accepted.clear(1);
        test("D04", edits.result().equals("header\n新值\nmiddle\nremove\ntail\nadded\n"), "middle deletion rejected");
        edits.accepted.clear();
        test("D05", edits.result().equals(left), "all changes restored");
        edits.accepted.set(1);
        test("D06", edits.result().equals("header\n旧值\nmiddle\ntail\n"), "only deletion applied");
        test("D07", new LineEdits(left, left).blocks.isEmpty(), "no-op has 0 blocks");
        test("D08", new LineEdits("", "a\n").result().equals("a\n") && new LineEdits("a\n", "").result().isEmpty()
                && new LineEdits("a", "a\n").result().equals("a\n"), "empty file and final newline preserved");
        String large = "1234\n".repeat(1100);
        LineEdits limited = new LineEdits(large, "X\n".repeat(1100));
        test("D09", limited.blocks.size() == 1 && limited.result().equals("X\n".repeat(1100)), "bounded LCS fallback");
        Random random = new Random(213233L);
        for (int i = 0; i < 1000; i++) {
            String a = text(random), b = text(random);
            LineEdits plan = new LineEdits(a, b);
            if (!plan.result().equals(b)) throw new AssertionError("D10 new " + i);
            plan.accepted.clear();
            if (!plan.result().equals(a)) throw new AssertionError("D10 old " + i);
        }
        test("D10", true, "1000 deterministic old/new round trips, seed 213233");
        List<String> kinds = List.of("allow_always", "reject_once", "allow_once");
        test("P01", ReviewChange.decision(kinds, true, false) == 2, "allow_once selected by kind");
        test("P02", ReviewChange.decision(kinds, true, true) < 0, "modified draft cannot approve original");
        test("P03", ReviewChange.decision(kinds, false, true) == 1
                && ReviewChange.decision(List.of("allow_always"), false, true) == -1, "reject_once or cancel");
        test("P04", ReviewChange.decision(List.of("allow_always"), true, false) == -1, "no permanent approval");

        transactions(root);
        Path file = root.resolve("电台.java"), link = root.resolve("link.java");
        String before = "旧值\n", after = "新值\n";
        ReviewChange c = change("电台.java", before, after);
        try {
            Files.writeString(file, "\ufeff旧值\r\n");
            c.verify(root, file, false, before, false, true, UTF_8, after);
            test("G01", Files.readString(file).equals("\ufeff旧值\r\n"), "UTF-8 BOM/CRLF validated, disk untouched");
            denied("G02", "未保存", () -> c.verify(root, file, false, before, true, true, UTF_8, after));
            denied("G03", "只读", () -> c.verify(root, file, false, before, false, false, UTF_8, after));
            denied("G04", "编辑器", () -> c.verify(root, file, false, "other", false, true, UTF_8, after));
            denied("G05", "编码", () -> c.verify(root, file, false, before, false, true, StandardCharsets.US_ASCII, after));
            Files.writeString(file, after);
            denied("G06", "磁盘", () -> c.verify(root, file, false, before, false, true, UTF_8, after));
            c.verify(root, file, true, after, false, true, UTF_8, before);
            test("G07", Files.readString(file).equals(after), "completed snapshot checked against new text");
            denied("G08", "项目内", () -> change("../outside", "a", "b").localFile(root));
            denied("G09", "版本库", () -> change(".git/config", "a", "b").localFile(root));
            denied("G10", "数据流", () -> change("file.java:stream", "a", "b").localFile(root));
            denied("G11", "预览", () -> change("电台.java", null, after)
                    .verify(root, file, true, after, false, true, UTF_8, "new"));
            denied("G12", "预览", () -> change("电台.java", after, "")
                    .verify(root, file, false, after, false, true, UTF_8, ""));
            denied("G13", "普通文件", () -> change("missing.java", "a", "b").localFile(root));
            try { Files.createSymbolicLink(link, file); }
            catch (IOException | UnsupportedOperationException ex) {
                System.out.println("SKIP G14 unavailable symlink " + ex.getClass().getSimpleName());
            }
            if (Files.isSymbolicLink(link))
                denied("G14", "符号链接", () -> change("link.java", before, after).localFile(root));
        } finally {
            Files.deleteIfExists(link);
            Files.deleteIfExists(file);
        }
    }

    private static final class FakeEdit implements ReviewTransaction.Edit {
        final Path file;
        String value = "a\nb\nc\n";
        String result = "A\nb\nc\n";
        int writes;
        boolean stale, fail;
        FakeEdit(Path file) { this.file = file; }
        public Path path() { return file; }
        public String text() { return value; }
        public String replacement() { return result; }
        public void validate() throws IOException { if (stale) throw new IOException("stale"); }
        public void replace(String next) {
            if (fail) throw new IllegalStateException("failed");
            value = next;
            writes++;
        }
    }

    private static void transactions(Path root) {
        FakeEdit first = new FakeEdit(root.resolve("A.java")), second = new FakeEdit(root.resolve("B.java"));
        List<FakeEdit> group = List.of(first, second);
        String original = first.value;
        second.stale = true;
        try { ReviewTransaction.apply(group); throw new AssertionError("expected conflict"); }
        catch (IllegalStateException expected) {
            test("M01", expected.getMessage().contains("stale") && first.writes == 0 && second.writes == 0,
                    "second file stale, zero writes");
        }
        second.stale = false;
        second.fail = true;
        try { ReviewTransaction.apply(group); throw new AssertionError("expected write failure"); }
        catch (IllegalStateException expected) {
            test("M02", first.text().equals(original) && second.text().equals(original) && first.writes == 2,
                    "second write failed, first document restored");
        }
        try { ReviewTransaction.apply(List.of(first, first)); throw new AssertionError("expected duplicate failure"); }
        catch (IllegalStateException expected) {
            test("M03", first.writes == 2, "duplicate path rejected before any additional write");
        }
        second.fail = false;
        LineEdits edits = new LineEdits(original, "A\nb\nC\n");
        edits.accepted.clear(1);
        first.result = edits.result();
        second.result = "manual edit";
        ReviewTransaction.apply(group);
        test("M04", first.text().equals("A\nb\nc\n") && second.text().equals("manual edit"),
                "partial selection and manual draft applied to two memory documents");
    }

    private static String text(Random r) {
        StringBuilder text = new StringBuilder();
        for (int i = r.nextInt(16); i > 0; i--)
            text.append(List.of("a", "b", "中文", "😀", "", "  ").get(r.nextInt(6))).append('\n');
        if (text.length() > 0 && r.nextBoolean()) text.setLength(text.length() - 1);
        return text.toString();
    }
}
