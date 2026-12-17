package com.workzenhr.modules.attendance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.workzenhr.common.BusinessException;
import org.junit.jupiter.api.Test;

class PunchGeoTest {

    @Test
    void nullBodyMeansNoLocation() {
        assertThat(PunchGeo.of(null, null, null)).isNull();
    }

    @Test
    void acceptsValidCoordinatesAndOptionalAccuracy() {
        PunchGeo geo = PunchGeo.of(18.5204, 73.8567, null);
        assertThat(geo).isNotNull();
        assertThat(geo.latitude()).isEqualTo(18.5204);
        assertThat(geo.longitude()).isEqualTo(73.8567);
        assertThat(geo.accuracyMeters()).isNull();
    }

    @Test
    void rejectsHalfCoordinates() {
        assertThatThrownBy(() -> PunchGeo.of(18.5, null, 10.0))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Both latitude and longitude");
        assertThatThrownBy(() -> PunchGeo.of(null, 73.8, 10.0))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Both latitude and longitude");
    }

    @Test
    void rejectsOutOfRangeOrNonFiniteCoordinates() {
        assertThatThrownBy(() -> PunchGeo.of(91.0, 73.8, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Latitude");
        assertThatThrownBy(() -> PunchGeo.of(-91.0, 73.8, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Latitude");
        assertThatThrownBy(() -> PunchGeo.of(18.5, 181.0, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Longitude");
        assertThatThrownBy(() -> PunchGeo.of(Double.NaN, 73.8, null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Latitude");
    }

    @Test
    void rejectsNegativeOrNonFiniteAccuracy() {
        assertThatThrownBy(() -> PunchGeo.of(18.5, 73.8, -1.0))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("accuracy");
        assertThatThrownBy(() -> PunchGeo.of(18.5, 73.8, Double.POSITIVE_INFINITY))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("accuracy");
    }
}
