package com.workzenhr.modules.attendance.application;

import com.workzenhr.common.BusinessException;

/**
 * Optional browser-reported location attached to a self punch (WEB/GPS).
 * Both coordinates must be present together; accuracy is the device's
 * reported radius in metres. Never required — a punch without location is
 * still valid, and the server rejects out-of-range values instead of storing
 * garbage.
 */
public record PunchGeo(Double latitude, Double longitude, Double accuracyMeters) {

    public static PunchGeo of(Double latitude, Double longitude, Double accuracyMeters) {
        if (latitude == null && longitude == null) {
            return null;
        }
        if (latitude == null || longitude == null) {
            throw new BusinessException("Both latitude and longitude are required.");
        }
        if (!Double.isFinite(latitude) || latitude < -90.0 || latitude > 90.0) {
            throw new BusinessException("Latitude must be between -90 and 90.");
        }
        if (!Double.isFinite(longitude) || longitude < -180.0 || longitude > 180.0) {
            throw new BusinessException("Longitude must be between -180 and 180.");
        }
        Double accuracy = accuracyMeters;
        if (accuracy != null && (!Double.isFinite(accuracy) || accuracy < 0.0)) {
            throw new BusinessException("Location accuracy must be zero or more.");
        }
        return new PunchGeo(latitude, longitude, accuracy);
    }
}
