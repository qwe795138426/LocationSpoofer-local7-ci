// SPDX-License-Identifier: GPL-3.0-or-later
package com.vincenthzr.locationspoofer.mapless;

public final class Wgs84EntryTest {
    private static int checks;
    private static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("check " + checks);
    }
    private static void rejected(String lat, String lon, Wgs84Entry.Error expected) {
        Wgs84Entry.Result r = Wgs84Entry.parse(lat, lon);
        check(r.error == expected && r.latitude == null && r.longitude == null);
    }
    public static void main(String[] args) {
        Wgs84Entry.Result valid = Wgs84Entry.parse(" +.5 ", "-0.25");
        check(valid.error == Wgs84Entry.Error.NONE && valid.latitude == .5 && valid.longitude == -.25);
        check(Wgs84Entry.parse("90", "-180").error == Wgs84Entry.Error.NONE);
        check(Wgs84Entry.parse("-90", "180").error == Wgs84Entry.Error.NONE);
        check(Wgs84Entry.parse("0", "0").error == Wgs84Entry.Error.NONE);
        rejected("90.001", "0", Wgs84Entry.Error.LATITUDE);
        rejected("90.000000000000000001", "0", Wgs84Entry.Error.LATITUDE);
        rejected("-90.001", "0", Wgs84Entry.Error.LATITUDE);
        rejected("0", "180.001", Wgs84Entry.Error.LONGITUDE);
        rejected("0", "-180.001", Wgs84Entry.Error.LONGITUDE);
        rejected(null, "0", Wgs84Entry.Error.LATITUDE);
        rejected("", "0", Wgs84Entry.Error.LATITUDE);
        rejected("NaN", "0", Wgs84Entry.Error.LATITUDE);
        rejected("Infinity", "0", Wgs84Entry.Error.LATITUDE);
        rejected("1e3", "0", Wgs84Entry.Error.LATITUDE);
        rejected("1,2", "0", Wgs84Entry.Error.LATITUDE);
        rejected("0", null, Wgs84Entry.Error.LONGITUDE);
        rejected("0", "9".repeat(65), Wgs84Entry.Error.LONGITUDE);
        System.out.println("PASS " + checks + " synthetic coordinate checks");
    }
}
