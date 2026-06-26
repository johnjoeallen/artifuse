package ie.bitstep.artifuse.model;

import java.util.Comparator;

/**
 * Comparator for Maven version strings.
 *
 * Sorting rules:
 * - Split versions by "." or "-"
 * - Compare segments numerically where both are digits, otherwise lexicographically
 * - SNAPSHOT versions sort after their base version but before the next stable version
 * - latest/release = highest non-SNAPSHOT
 */
public class VersionComparator implements Comparator<String> {

    public static final VersionComparator INSTANCE = new VersionComparator();

    @Override
    public int compare(String v1, String v2) {
        if (v1 == null && v2 == null) return 0;
        if (v1 == null) return -1;
        if (v2 == null) return 1;

        String[] parts1 = v1.split("[.\\-]");
        String[] parts2 = v2.split("[.\\-]");

        int len = Math.max(parts1.length, parts2.length);
        for (int i = 0; i < len; i++) {
            String p1 = i < parts1.length ? parts1[i] : "";
            String p2 = i < parts2.length ? parts2[i] : "";

            // SNAPSHOT qualifier sorts after base but before next release
            boolean snap1 = "SNAPSHOT".equals(p1);
            boolean snap2 = "SNAPSHOT".equals(p2);

            if (snap1 && snap2) return 0;
            if (snap1) return 1;  // SNAPSHOT > nothing (it comes after base)
            if (snap2) return -1;

            // Both are empty
            if (p1.isEmpty() && p2.isEmpty()) continue;
            if (p1.isEmpty()) return -1;
            if (p2.isEmpty()) return 1;

            int cmp;
            if (isNumeric(p1) && isNumeric(p2)) {
                cmp = Long.compare(Long.parseLong(p1), Long.parseLong(p2));
            } else {
                cmp = p1.compareTo(p2);
            }
            if (cmp != 0) return cmp;
        }
        return 0;
    }

    /**
     * Returns true if the version is a stable release (non-SNAPSHOT).
     */
    public boolean isRelease(String version) {
        return version != null && !version.endsWith("-SNAPSHOT") && !version.endsWith(".SNAPSHOT");
    }

    private boolean isNumeric(String s) {
        if (s == null || s.isEmpty()) return false;
        for (char c : s.toCharArray()) {
            if (!Character.isDigit(c)) return false;
        }
        return true;
    }
}
