package com.company.ecommerce.shipping.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProvinceNamesTest {

    @Test
    void removesDiacriticsAndCase() {
        assertThat(ProvinceNames.normalize("Hồ Chí Minh")).isEqualTo("ho chi minh");
        assertThat(ProvinceNames.normalize("Đà Nẵng")).isEqualTo("da nang");
    }

    @Test
    void dropsCityAndProvincePrefixes() {
        assertThat(ProvinceNames.normalize("TP. Hồ Chí Minh")).isEqualTo("ho chi minh");
        assertThat(ProvinceNames.normalize("Thành phố Hà Nội")).isEqualTo("ha noi");
        assertThat(ProvinceNames.normalize("  tỉnh   Bình  Dương ")).isEqualTo("binh duong");
    }

    @Test
    void nullBecomesEmpty() {
        assertThat(ProvinceNames.normalize(null)).isEmpty();
    }
}
