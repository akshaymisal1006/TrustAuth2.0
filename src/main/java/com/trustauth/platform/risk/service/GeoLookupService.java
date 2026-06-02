package com.trustauth.platform.risk.service;

import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.model.CityResponse;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.net.InetAddress;

// TrustAuth | Module: risk | Phase 6
// Tool: Kimi K2.6 | Spec: TECH_SPEC_25_RISK_P2_GEO_DETECTION.md
@Service
@Slf4j
public class GeoLookupService {

    @Value("${trustauth.geoip.db-path:classpath:geoip/GeoLite2-City.mmdb}")
    private Resource dbPath;

    private DatabaseReader reader;

    @PostConstruct
    public void init() {
        try {
            reader = new DatabaseReader.Builder(dbPath.getInputStream()).build();
            log.info("MaxMind GeoLite2 database loaded successfully");
        } catch (Exception e) {
            log.warn("GeoLite2 database not found — geo signals disabled. Path: {}", dbPath);
            reader = null;
        }
    }

    public record GeoLocation(String countryCode, String city, double latitude, double longitude) {
        public static GeoLocation unknown() {
            return new GeoLocation(null, null, 0.0, 0.0);
        }
    }

    public GeoLocation lookup(String ipAddress) {
        if (reader == null || ipAddress == null) return GeoLocation.unknown();
        if (isPrivateIp(ipAddress)) return GeoLocation.unknown();
        try {
            InetAddress inet = InetAddress.getByName(ipAddress);
            CityResponse response = reader.city(inet);
            String countryCode = response.getCountry().getIsoCode();
            String city = response.getCity().getName();
            double lat = response.getLocation().getLatitude() != null
                    ? response.getLocation().getLatitude() : 0.0;
            double lon = response.getLocation().getLongitude() != null
                    ? response.getLocation().getLongitude() : 0.0;
            return new GeoLocation(countryCode, city, lat, lon);
        } catch (Exception e) {
            log.debug("GeoIP lookup failed for ip={}: {}", ipAddress, e.getMessage());
            return GeoLocation.unknown();
        }
    }

    private boolean isPrivateIp(String ip) {
        return ip.startsWith("127.") || ip.startsWith("192.168.")
                || ip.startsWith("10.") || ip.equals("::1")
                || ip.startsWith("172.16.") || ip.startsWith("172.17.")
                || ip.startsWith("172.18.") || ip.startsWith("172.19.")
                || ip.startsWith("172.2") || ip.startsWith("172.30.")
                || ip.startsWith("172.31.");
    }
}
