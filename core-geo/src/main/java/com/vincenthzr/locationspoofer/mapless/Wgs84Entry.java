// SPDX-License-Identifier: GPL-3.0-or-later
package com.vincenthzr.locationspoofer.mapless;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/** Validates explicit WGS-84 decimal degrees. No map SDK, I/O or conversion. */
public final class Wgs84Entry {
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");

    private Wgs84Entry() {}

    public enum Error { NONE, LATITUDE, LONGITUDE }

    public static final class Result {
        public final Error error;
        public final Double latitude;
        public final Double longitude;

        private Result(Error error, Double latitude, Double longitude) {
            this.error = error;
            this.latitude = latitude;
            this.longitude = longitude;
        }
    }

    public static Result parse(String latitude, String longitude) {
        Double lat = number(latitude, 90.0);
        if (lat == null) return new Result(Error.LATITUDE, null, null);
        Double lon = number(longitude, 180.0);
        if (lon == null) return new Result(Error.LONGITUDE, null, null);
        return new Result(Error.NONE, lat, lon);
    }

    private static Double number(String raw, double limit) {
        if (raw == null) return null;
        String text = raw.trim();
        if (text.length() > 64 || !DECIMAL.matcher(text).matches()) return null;
        try {
            BigDecimal exact = new BigDecimal(text);
            if (exact.abs().compareTo(BigDecimal.valueOf(limit)) > 0) return null;
            double value = exact.doubleValue();
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
