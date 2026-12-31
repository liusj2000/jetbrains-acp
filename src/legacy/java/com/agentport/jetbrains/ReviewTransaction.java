package com.agentport.jetbrains;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** Run in a single IDEA write command. Disk persistence is a separate, non-atomic step. */
final class ReviewTransaction {
    interface Edit {
        Path path();
        void validate() throws IOException;
        String text();
        String replacement();
        void replace(String value);
    }

    static <T extends Edit> void apply(List<T> batch) {
        Set<Path> paths = new HashSet<>();
        List<String> originals = new ArrayList<>();
        for (T edit : batch) {
            if (!paths.add(edit.path())) throw new IllegalStateException("同一路径不能同时写入两份快照");
            try { edit.validate(); }
            catch (IOException e) { throw new IllegalStateException(edit.path() + "  " + e.getMessage(), e); }
            originals.add(edit.text());
        }
        int index = 0;
        try {
            for (; index < batch.size(); index++) {
                T edit = batch.get(index);
                edit.replace(edit.replacement());
                if (!edit.text().equals(edit.replacement())) throw new IllegalStateException("编辑器未接受变更");
            }
        } catch (RuntimeException error) {
            for (int i = index; i >= 0; i--) {
                T edit = batch.get(i);
                try {
                    if (edit.text().equals(edit.replacement())) edit.replace(originals.get(i));
                } catch (RuntimeException rollback) { error.addSuppressed(rollback); }
            }
            throw error;
        }
    }
}
