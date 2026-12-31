package com.agentport.jetbrains;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;
import static com.agentport.jetbrains.AcpClient.str;

/** An ACP text snapshot. No assumption that permissions and completed updates coincide. */
final class ReviewChange {
    static final int MAX_TEXT = 1024 * 1024;
    final String path, before, after;
    final boolean added;

    private ReviewChange(String path, String oldText, String newText) {
        this.path = path;
        added = oldText == null;
        before = added ? "" : lf(oldText);
        after = lf(newText);
    }

    static String lf(String text) { return text.replace("\r\n", "\n").replace('\r', '\n'); }

    static final class Batch {
        final List<ReviewChange> changes = new ArrayList<>();
        int skipped;
        long weight;
    }

    private static boolean string(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString();
    }

    static Batch parse(JsonObject call) {
        Batch result = new Batch();
        JsonElement content = call.get("content");
        if (content == null || !content.isJsonArray()) return result;
        for (JsonElement entry : content.getAsJsonArray()) {
            if (!entry.isJsonObject()) continue;
            JsonObject obj = entry.getAsJsonObject();
            if (!"diff".equals(str(obj, "type"))) continue;
            JsonElement old = obj.get("oldText"), next = obj.get("newText");
            String path = str(obj, "path");
            if (!string(obj.get("path")) || path.isBlank() || path.length() > 4096 ||
                    path.chars().anyMatch(Character::isISOControl) || !string(next) ||
                    (old != null && !old.isJsonNull() && !string(old))) {
                result.skipped++;
                continue;
            }
            String left = string(old) ? old.getAsString() : null, right = next.getAsString();
            int length = (left == null ? 0 : left.length()) + right.length();
            if (length > MAX_TEXT || result.weight + length > 4L * MAX_TEXT ||
                    result.changes.size() >= 64 || right.indexOf('\0') >= 0 ||
                    (left != null && left.indexOf('\0') >= 0)) {
                result.skipped++;
                continue;
            }
            result.weight += length;
            result.changes.add(new ReviewChange(path, left, right));
        }
        return result;
    }

    String expected(boolean completed) { return completed ? after : before; }

    // Only the IDE apply path is constrained here. OpenCode runs under its own permission policy.
    Path localFile(Path project) throws IOException {
        if (path.startsWith("\\\\") || path.startsWith("//") || path.matches(".*(?<!^[a-zA-Z]):.*"))
            throw new IOException("不支持网络路径或数据流");
        Path root = project.toAbsolutePath().normalize();
        Path file = root.resolve(path).normalize();
        if (!file.startsWith(root) || file.equals(root)) throw new IOException("文件不在项目内");
        Path part = root;
        for (Path segment : root.relativize(file)) {
            part = part.resolve(segment);
            if (segment.toString().equalsIgnoreCase(".git") || Files.isSymbolicLink(part))
                throw new IOException("禁止通过版本库目录或符号链接写入");
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ||
                !file.toRealPath().startsWith(root.toRealPath())) throw new IOException("目标不是项目内的现有普通文件");
        return file;
    }

    void verify(Path project, Path original, boolean completed, String document, boolean dirty,
                boolean writable, Charset encoding, String draft) throws IOException {
        if (added || after.isEmpty()) throw new IOException("新增、删除或清空只能预览");
        if (!localFile(project).equals(original)) throw new IOException("目标路径已变化");
        if (dirty) throw new IOException("存在未保存的编辑，请先处理并重新审查");
        if (!writable || !Files.isWritable(original)) throw new IOException("文件只读");
        if (!expected(completed).equals(document)) throw new IOException("编辑器内容已变化，停止覆盖");
        if (draft.length() > MAX_TEXT || draft.indexOf('\0') >= 0 || !encoding.newEncoder().canEncode(draft))
            throw new IOException("结果过大、含空字符或无法按原编码保存");
        if (Files.size(original) > 4L * MAX_TEXT) throw new IOException("文件过大");
        String disk = Files.readString(original, encoding);
        if (disk.startsWith("\ufeff")) disk = disk.substring(1);
        if (!lf(disk).equals(document)) throw new IOException("磁盘文件已变化，请刷新后重新审查");
    }

    /** A completed edit may be reverted. A local replacement must never authorize the original tool. */
    static int decision(List<String> kinds, boolean allowOriginal, boolean modified) {
        if (allowOriginal && modified) return -1;
        return kinds.indexOf(allowOriginal ? "allow_once" : "reject_once");
    }
}
