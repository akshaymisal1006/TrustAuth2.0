package com.trustauth.platform.risk.service;

import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.model.CityResponse;
import com.maxmind.geoip2.record.City;
import com.maxmind.geoip2.record.Country;
import com.maxmind.geoip2.record.Location;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.InetAddress;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Unit tests for GeoLookupService — validates private IP filtering,
 * MaxMind DB lookups, and graceful degradation.
 */
@ExtendWith(MockitoExtension.class)
class GeoLookupServiceTest {

    @InjectMocks
    private GeoLookupService geoLookupService;

    @Mock
    private DatabaseReader mockReader;

    @BeforeEach
    void setUp() {
        // Inject mocked reader to bypass @PostConstruct file loading
        ReflectionTestUtils.setField(geoLookupService, "reader", mockReader);
    }

    @Test
    @DisplayName("Private IP addresses return unknown GeoLocation")
    void privateIp_returnsUnknown() {
        GeoLookupService.GeoLocation result = geoLookupService.lookup("192.168.1.100");
        assertThat(result).isEqualTo(GeoLookupService.GeoLocation.unknown());
    }

    @Test
    @DisplayName("Valid public IP returns country code and city")
    void validPublicIp_returnsGeoData() throws Exception {
        CityResponse mockResponse = org.mockito.Mockito.mock(CityResponse.class);
        Country mockCountry = org.mockito.Mockito.mock(Country.class);
        City mockCity = org.mockito.Mockito.mock(City.class);
        Location mockLocation = org.mockito.Mockito.mock(Location.class);

        when(mockCountry.getIsoCode()).thenReturn("US");
        when(mockCity.getName()).thenReturn("New York");
        when(mockLocation.getLatitude()).thenReturn(40.7128);
        when(mockLocation.getLongitude()).thenReturn(-74.0060);

        when(mockResponse.getCountry()).thenReturn(mockCountry);
        when(mockResponse.getCity()).thenReturn(mockCity);
        when(mockResponse.getLocation()).thenReturn(mockLocation);

        when(mockReader.city(any(InetAddress.class))).thenReturn(mockResponse);

        GeoLookupService.GeoLocation result = geoLookupService.lookup("8.8.8.8");

        assertThat(result.countryCode()).isEqualTo("US");
        assertThat(result.city()).isEqualTo("New York");
        assertThat(result.latitude()).isEqualTo(40.7128);
        assertThat(result.longitude()).isEqualTo(-74.0060);
    }

    @Test
    @DisplayName("Unknown or invalid IP handles gracefully without exception")
    void invalidIp_handlesGracefully() {
        assertThatNoException().isThrownBy(() -> {
            GeoLookupService.GeoLocation result = geoLookupService.lookup("invalid-ip-address");
            assertThat(result).isEqualTo(GeoLookupService.GeoLocation.unknown());
        });
    }

    @Test
    @DisplayName("Null IP returns unknown GeoLocation")
    void nullIp_returnsUnknown() {
        GeoLookupService.GeoLocation result = geoLookupService.lookup(null);
        assertThat(result).isEqualTo(GeoLookupService.GeoLocation.unknown());
    }

    @Test
    @DisplayName("When reader is null, any IP returns unknown")
    void nullReader_returnsUnknown() {
        ReflectionTestUtils.setField(geoLookupService, "reader", null);
        GeoLookupService.GeoLocation result = geoLookupService.lookup("8.8.8.8");
        assertThat(result).isEqualTo(GeoLookupService.GeoLocation.unknown());
    }
}
