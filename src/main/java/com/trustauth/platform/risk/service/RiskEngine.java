package com.trustauth.platform.risk.service;

import com.trustauth.platform.risk.dto.RiskResult;
import com.trustauth.platform.risk.entity.LoginHistory;
import com.trustauth.platform.risk.entity.RiskLevel;
import com.trustauth.platform.risk.repository.LoginHistoryRepository;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// TrustAuth | Module: risk | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_24 + 25 + 26
@Slf4j
@Service
@RequiredArgsConstructor
public class RiskEngine {

    private final LoginHistoryRepository loginHistoryRepository;
    private final UserService userService;
    private final ImpossibleTravelDetector travelDetector;

    public RiskResult evaluate(UUID userId,
                                String ipAddress,
                                String deviceFingerprint,
                                GeoLookupService.GeoLocation geo) {
        int score = 0;
        List<String> factors = new ArrayList<>();

        // 1. New device signal
        if (!loginHistoryRepository.existsByUserIdAndDeviceFingerprint(userId, deviceFingerprint)) {
            score += 25;
            factors.add("New device detected");
            log.debug("Risk signal triggered for userId={}: New device detected", userId);
        }

        // 2. Failed attempt velocity signal
        OffsetDateTime tenMinutesAgo = OffsetDateTime.now().minusMinutes(10);
        long failedCount = loginHistoryRepository.countFailedAttemptsSince(userId, tenMinutesAgo);
        if (failedCount >= 3) {
            score += 20;
            factors.add("Multiple recent failed attempts");
            log.debug("Risk signal triggered for userId={}: Multiple recent failed attempts (count={})", userId, failedCount);
        }

        // 3. Previously locked signal
        User user = userService.getById(userId);
        if (user.getLockedUntil() != null
                && user.getLockedUntil().isAfter(OffsetDateTime.now().minusHours(24))) {
            score += 20;
            factors.add("Account was recently locked");
            log.debug("Risk signal triggered for userId={}: Account was recently locked", userId);
        }

        // 4. Unusual hour signal
        int utcHour = OffsetDateTime.now(ZoneOffset.UTC).getHour();
        if (utcHour >= 23 || utcHour < 5) {
            score += 10;
            factors.add("Unusual login hour");
            log.debug("Risk signal triggered for userId={}: Unusual login hour (UTC hour={})", userId, utcHour);
        }

        // 5. Geo mismatch signal (SPEC_25)
        if (geo != null && geo.countryCode() != null) {
            List<String> recentCountries = loginHistoryRepository
                    .findRecentCountryCodes(userId, PageRequest.of(0, 5));

            if (!recentCountries.isEmpty() && !recentCountries.contains(geo.countryCode())) {
                score += 30;
                factors.add("Login from new country: " + geo.countryCode());
                log.debug("Risk signal: geo mismatch for userId={} currentCountry={} knownCountries={}",
                        userId, geo.countryCode(), recentCountries);
            }
        }

        // 6. Impossible travel signal (SPEC_26)
        if (geo != null && geo.latitude() != 0.0 && geo.longitude() != 0.0) {
            List<LoginHistory> lastLogins =
                    loginHistoryRepository.findLastSuccessfulLoginWithGeo(userId, PageRequest.of(0, 1));
            if (!lastLogins.isEmpty()) {
                LoginHistory lastLogin = lastLogins.get(0);
                ImpossibleTravelDetector.TravelCheck travel =
                        travelDetector.check(lastLogin, geo.latitude(), geo.longitude());
                if (travel.impossible()) {
                    score += 50;
                    long minutes = java.time.Duration.between(
                            lastLogin.getCreatedAt(), OffsetDateTime.now()).toMinutes();
                    factors.add(String.format(
                            "Impossible travel detected: %.0f km in %.0f min (%.0f km/h)",
                            travel.distanceKm(), minutes, travel.speedKmh()));
                    log.warn("Impossible travel for userId={}: {}km at {}km/h",
                            userId, (int) travel.distanceKm(), (int) travel.speedKmh());
                }
            }
        }

        score = Math.min(score, 100);
        RiskLevel level = RiskLevel.fromScore(score);

        log.debug("Risk evaluation complete for userId={}: score={}, level={}, factors={}",
                userId, score, level, factors);

        return new RiskResult(score, level, factors);
    }
}
