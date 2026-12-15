// SPDX-License-Identifier: GPL-3.0-or-later
package android.os;

/**
 * Minimal JVM unit-test stub for {@link android.os.Trace} so Compose Runtime
 * {@code Recomposer} tests can execute without Robolectric or modifying build config.
 */
public final class Trace {
    private Trace() {}

    public static void beginSection(String sectionName) {}

    public static void endSection() {}
}
