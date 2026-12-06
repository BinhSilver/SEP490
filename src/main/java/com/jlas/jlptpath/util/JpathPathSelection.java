package com.jlas.jlptpath.util;

import java.util.function.Supplier;

/** The JLPT path selected by an authenticated request; absent for older single-path links and scheduled work. */
public final class JpathPathSelection {
    private static final ThreadLocal<Long> CURRENT = new ThreadLocal<>();

    private JpathPathSelection() {}

    public static Long current() { return CURRENT.get(); }

    public static void set(Long pathId) {
        if (pathId == null) CURRENT.remove(); else CURRENT.set(pathId);
    }

    public static void clear() { CURRENT.remove(); }

    public static <T> T with(Long pathId, Supplier<T> action) {
        Long previous = CURRENT.get();
        set(pathId);
        try { return action.get(); }
        finally { set(previous); }
    }
}
