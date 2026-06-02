package com.trustauth.platform.risk.service;

import com.trustauth.platform.risk.entity.LoginHistory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for ImpossibleTravelDetector — validates distance/speed
 * calculations and boundary conditions.
 */
class ImpossibleTravelDetectorTest {

    private final ImpossibleTravelDetector detector = new ImpossibleTravelDetector();

    private LoginHistory lastLogin;

    @BeforeEach
    void setUp() {
        lastLogin = new LoginHistory();
        lastLogin.setLatitude(40.7128);
        lastLogin.setLongitude(-74.0060);
        org.springframework.test.util.ReflectionTestUtils.setField(
                lastLogin, "createdAt", OffsetDateTime.now().minusMinutes(10));
    }

    @Test
    @DisplayName("Same city login is NOT impossible travel")
    void sameCity_isNotImpossible() {
        // New York -> New York (approx same coords)
        var result = detector.check(lastLogin, 40.7306, -73.9352);
        assertThat(result.impossible()).isFalse();
    }

    @Test
    @DisplayName("Login from 10,000km away in 10 minutes IS impossible travel")
    void tenThousandKmInTenMin_isImpossible() {
        // New York -> Sydney (~15,988 km)
        var result = detector.check(lastLogin, -33.8688, 151.2093);
        assertThat(result.impossible()).isTrue();
        assertThat(result.distanceKm()).isGreaterThan(15000);
        assertThat(result.speedKmh()).isGreaterThan(900.0);
    }

    @Test
    @DisplayName("First ever login (no previous geo) is NOT impossible travel")
    void noPreviousGeo_isNotImpossible() {
        lastLogin.setLatitude(null);
        lastLogin.setLongitude(null);
        var result = detector.check(lastLogin, 48.8566, 2.3522);
        assertThat(result.impossible()).isFalse();
    }

    @Test
    @DisplayName("Login within 100km distance threshold is NOT impossible travel")
    void within100km_isNotImpossible() {
        // New York -> Philadelphia (~130 km) — but we'll use a closer point
        // Actually let's use a point ~80km away
        // 40.7128, -74.0060 -> ~40.2, -74.0 is about 57km
        var result = detector.check(lastLogin, 40.2, -74.0);
        assertThat(result.impossible()).isFalse();
        assertThat(result.distanceKm()).isLessThan(100.0);
    }

    @Test
    @DisplayName("Speed exactly at MAX_SPEED_KMH boundary is NOT flagged")
    void speedAtBoundary_isNotImpossible() {
        // We need to construct a scenario where speed is exactly 900 km/h
        // distance = speed * time. In 1 hour, 900km would give exactly 900 km/h.
        // Let's use 1 hour and 900km distance.
        org.springframework.test.util.ReflectionTestUtils.setField(
                lastLogin, "createdAt", OffsetDateTime.now().minusHours(1));
        // New York -> point roughly 900km north
        // 1 degree latitude ≈ 111km, so 900km ≈ 8.1 degrees
        var result = detector.check(lastLogin, 48.8, -74.0060);
        // This should be approximately 900km in 1 hour
        assertThat(result.speedKmh()).isLessThanOrEqualTo(900.0);
        assertThat(result.impossible()).isFalse();
    }

    @Test
    @DisplayName("Login with zero previous coordinates is NOT impossible travel")
    void zeroPreviousCoords_isNotImpossible() {
        lastLogin.setLatitude(0.0);
        lastLogin.setLongitude(0.0);
        var result = detector.check(lastLogin, 48.8566, 2.3522);
        assertThat(result.impossible()).isFalse();
    }
}
