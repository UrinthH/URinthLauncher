package net.kdt.pojavlaunch.home;

/** Small formatting helpers for the numbers on the home screen. Plain logic, unit-tested. */
public final class HomeFacts {
    private HomeFacts() {}

    /** Memory of 1 GB and more is shown in gigabytes, anything smaller in megabytes. */
    public static boolean inGigabytes(int megabytes) {
        return megabytes >= 1024;
    }

    /**
     * Gigabytes with at most one decimal and no trailing ".0": 1536 gives "1.5", 2048 gives "2".
     * Always uses a dot, whatever the phone's language, so the number looks the same everywhere.
     */
    public static String gigabytes(int megabytes) {
        if (megabytes <= 0) return "0";
        long tenths = (megabytes * 10L + 512L) / 1024L;
        long whole = tenths / 10L;
        long decimal = tenths % 10L;
        return decimal == 0L ? Long.toString(whole) : whole + "." + decimal;
    }
}
