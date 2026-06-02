package com.trustauth.platform.risk.service;

import com.trustauth.platform.risk.entity.LoginHistory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;

// TrustAuth | Module: risk | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_26_RISK_P3_IMPOSSIBLE_TRAVEL.md
@Component
public class ImpossibleTravelDetector {

    private static final double EARTH_RADIUS_KM = 6371.0;
    private static final double MAX_SPEED_KMH   = 900.0;

    public record TravelCheck(boolean impossible, double distanceKm, double speedKmh) {}

    public TravelCheck check(LoginHistory lastLogin, double currentLat, double currentLon) {
        if (lastLogin == null
                || lastLogin.getLatitude() == null || lastLogin.getLongitude() == null
                || lastLogin.getCreatedAt() == null
                || (lastLogin.getLatitude() == 0.0 && lastLogin.getLongitude() == 0.0)) {
            return new TravelCheck(false, 0.0, 0.0);
        }

        double distanceKm = haversine(
                lastLogin.getLatitude(), lastLogin.getLongitude(),
                currentLat, currentLon
        );

        long secondsBetween = Duration.between(
                lastLogin.getCreatedAt(), OffsetDateTime.now()
        ).getSeconds();

        if (secondsBetween <= 0) return new TravelCheck(false, distanceKm, 0.0);

        double hours = secondsBetween / 3600.0;
        double speedKmh = distanceKm / hours;

        boolean impossible = speedKmh > MAX_SPEED_KMH && distanceKm > 100.0;
        return new TravelCheck(impossible, distanceKm, speedKmh);
    }

    private double haversine(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }
}
