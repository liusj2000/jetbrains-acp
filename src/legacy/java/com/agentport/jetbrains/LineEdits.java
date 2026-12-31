package com.agentport.jetbrains;

import java.util.*;

/** Line tokens own their terminators, including a possibly absent final newline. */
final class LineEdits {
    static final class Block {
        final int line, start, end;
        final String replacement;
        Block(int line, int start, int end, String replacement) {
            this.line = line;
            this.start = start;
            this.end = end;
            this.replacement = replacement;
        }
        @Override public String toString() {
            return "原文第 " + (line + 1) + " 行 · " +
                    (start == end ? "插入" : replacement.isEmpty() ? "删除" : "替换");
        }
    }

    final List<Block> blocks = new ArrayList<>();
    private final String before;
    final BitSet accepted = new BitSet();

    LineEdits(String before, String after) {
        this.before = before;
        if (before.equals(after)) return;
        if (before.chars().filter(c -> c == '\n').count() + after.chars().filter(c -> c == '\n').count() > 40000) {
            blocks.add(new Block(0, 0, before.length(), after));
        } else {
            build(before.split("(?<=\\n)"), after.split("(?<=\\n)"));
        }
        accepted.set(0, blocks.size());
    }

    private void build(String[] a, String[] b) {
        int first = 0, n = a.length, m = b.length, position = 0;
        while (first < n && first < m && a[first].equals(b[first])) position += a[first++].length();
        while (n > first && m > first && a[n - 1].equals(b[m - 1])) { n--; m--; }
        // Bound the LCS table on the UI thread. Native diff and manual editing remain available.
        int rows = n - first, cols = m - first;
        if (rows == 0 || cols == 0 || (long) rows * cols > 1_000_000L) {
            int end = position;
            for (int i = first; i < n; i++) end += a[i].length();
            blocks.add(new Block(first, position, end, String.join("", Arrays.copyOfRange(b, first, m))));
            return;
        }
        int[][] lengths = new int[rows + 1][cols + 1];
        for (int i = rows - 1; i >= 0; i--)
            for (int j = cols - 1; j >= 0; j--)
                lengths[i][j] = a[first + i].equals(b[first + j]) ? 1 + lengths[i + 1][j + 1]
                        : Math.max(lengths[i + 1][j], lengths[i][j + 1]);
        int i = 0, j = 0;
        while (i < rows || j < cols) {
            int start = position, line = first + i;
            StringBuilder replacement = new StringBuilder();
            while (i < rows || j < cols) {
                if (i < rows && j < cols && a[first + i].equals(b[first + j])) break;
                if (i < rows && (j == cols || lengths[i + 1][j] >= lengths[i][j + 1]))
                    position += a[first + i++].length();
                else replacement.append(b[first + j++]);
            }
            if (position != start || replacement.length() != 0)
                blocks.add(new Block(line, start, position, replacement.toString()));
            if (i < rows && j < cols) { position += a[first + i++].length(); j++; }
        }
    }

    String result() {
        StringBuilder out = new StringBuilder();
        int offset = 0;
        for (int i = 0; i < blocks.size(); i++) {
            Block block = blocks.get(i);
            out.append(before, offset, block.start);
            if (accepted.get(i)) out.append(block.replacement);
            else out.append(before, block.start, block.end);
            offset = block.end;
        }
        return out.append(before, offset, before.length()).toString();
    }
}
