package io.flagship.core.operators;

import java.util.Arrays;

/**
 * Semantic version (major.minor.patch[-prerelease][+build]) with Semantic Versioning 2.0 ordering:
 * a pre-release sorts before its release, build metadata is ignored. "v" prefix and missing
 * minor/patch ("2", "2.1") are accepted.
 */
public record SemVer(int major, int minor, int patch, String[] preRelease) implements Comparable<SemVer> {

    public static SemVer parse(String text) {
        SemVer v = tryParse(text);
        if (v == null) {
            throw new IllegalArgumentException("not a semantic version: '" + text + "'");
        }
        return v;
    }

    /** Returns null instead of throwing, for attribute values that may be anything. */
    public static SemVer tryParse(String text) {
        if (text == null) {
            return null;
        }
        String s = text.trim();
        if (s.startsWith("v") || s.startsWith("V")) {
            s = s.substring(1);
        }
        int plus = s.indexOf('+');
        if (plus >= 0) {
            s = s.substring(0, plus);
        }
        String pre = null;
        int dash = s.indexOf('-');
        if (dash >= 0) {
            pre = s.substring(dash + 1);
            s = s.substring(0, dash);
        }
        int[] nums = new int[3];
        int part = 0;
        int digits = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '.') {
                if (digits == 0 || ++part > 2) {
                    return null;
                }
                digits = 0;
            } else if (ch >= '0' && ch <= '9' && digits < 9) {
                nums[part] = nums[part] * 10 + (ch - '0');
                digits++;
            } else {
                return null;
            }
        }
        if (digits == 0) {
            return null;
        }
        String[] preParts = pre == null || pre.isEmpty() ? new String[0] : pre.split("\\.");
        return new SemVer(nums[0], nums[1], nums[2], preParts);
    }

    @Override
    public int compareTo(SemVer o) {
        int c = Integer.compare(major, o.major);
        if (c != 0) {
            return c;
        }
        c = Integer.compare(minor, o.minor);
        if (c != 0) {
            return c;
        }
        c = Integer.compare(patch, o.patch);
        if (c != 0) {
            return c;
        }
        // a release (no pre-release) is greater than any pre-release of the same version
        if (preRelease.length == 0 || o.preRelease.length == 0) {
            if (preRelease.length == o.preRelease.length) {
                return 0;
            }
            return preRelease.length == 0 ? 1 : -1;
        }
        for (int i = 0; i < Math.min(preRelease.length, o.preRelease.length); i++) {
            c = comparePreId(preRelease[i], o.preRelease[i]);
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(preRelease.length, o.preRelease.length);
    }

    private static int comparePreId(String a, String b) {
        boolean an = !a.isEmpty() && a.chars().allMatch(Character::isDigit);
        boolean bn = !b.isEmpty() && b.chars().allMatch(Character::isDigit);
        if (an && bn) {
            return Long.compare(Long.parseLong(a), Long.parseLong(b));
        }
        if (an) {
            return -1;
        }
        if (bn) {
            return 1;
        }
        return a.compareTo(b);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof SemVer v && compareTo(v) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * (31 * major + minor) + patch) + Arrays.hashCode(preRelease);
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch + (preRelease.length == 0 ? "" : "-" + String.join(".", preRelease));
    }
}
