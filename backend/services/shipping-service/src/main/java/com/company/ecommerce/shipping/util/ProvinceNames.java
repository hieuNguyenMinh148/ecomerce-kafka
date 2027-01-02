package com.company.ecommerce.shipping.util;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Turns whatever the customer typed into the key used in shipping_rates:
 * "Hồ Chí Minh", "TP. Hồ Chí Minh" and "ho chi minh" all become "ho chi minh".
 * A province dropdown in the storefront is still the reliable fix; this keeps free text working.
 */
public final class ProvinceNames {

    private ProvinceNames() {
    }

    public static String normalize(String province) {
        if (province == null) {
            return "";
        }
        String folded = Normalizer.normalize(province.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
        return folded.replaceFirst("^(tp\\.?|thanh pho|tinh)\\s+", "");
    }
}
