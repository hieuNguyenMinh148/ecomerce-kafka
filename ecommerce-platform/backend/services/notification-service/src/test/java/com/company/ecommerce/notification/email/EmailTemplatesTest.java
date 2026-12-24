package com.company.ecommerce.notification.email;

import com.company.ecommerce.notification.config.NotificationProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplatesTest {

    private final NotificationProperties properties = new NotificationProperties();
    private final EmailTemplates templates = new EmailTemplates(properties);

    @Test
    void orderReferenceIsTheFirstEightCharactersInUpperCase() {
        UUID id = UUID.fromString("1a2b3c4d-0000-0000-0000-000000000000");

        assertThat(EmailTemplates.ref(id)).isEqualTo("#1A2B3C4D");
    }

    @Test
    void orderConfirmedMentionsTheReferenceAndTheTotal() {
        UUID id = UUID.fromString("1a2b3c4d-0000-0000-0000-000000000000");

        EmailTemplates.Content content = templates.orderConfirmed("An", id, new BigDecimal("500000"), "VND");

        assertThat(content.subject()).contains("#1A2B3C4D");
        assertThat(content.body()).startsWith("Xin chào An,").contains("VND").containsAnyOf("500.000", "500,000");
    }

    @Test
    void passwordResetLinkPointsToTheStorefrontWithTheToken() {
        properties.setFrontendUrl("https://shop.example.com");

        EmailTemplates.Content content = templates.passwordReset("An", "tok-123");

        assertThat(content.body()).contains("https://shop.example.com/reset-password?token=tok-123");
    }

    @Test
    void missingNameFallsBackToAGenericGreeting() {
        assertThat(templates.welcome(null).body()).startsWith("Xin chào,");
        assertThat(templates.welcome("  ").body()).startsWith("Xin chào,");
    }

    @Test
    void shipmentUpdatesDescribeEachNotifiedStep() {
        UUID id = UUID.randomUUID();

        assertThat(templates.shipmentUpdated("An", id, "PICKED_UP", "TRK1").body()).contains("lấy hàng");
        assertThat(templates.shipmentUpdated("An", id, "OUT_FOR_DELIVERY", "TRK1").body()).contains("đang trên đường");
        assertThat(templates.shipmentUpdated("An", id, "DELIVERY_FAILED", "TRK1").body()).contains("chưa thành công");
    }

    @Test
    void cancellationShowsTheReasonWhenThereIsOne() {
        UUID id = UUID.randomUUID();

        assertThat(templates.orderCancelled("An", id, "Out of stock").body()).contains("Lý do: Out of stock");
        assertThat(templates.orderCancelled("An", id, null).body()).doesNotContain("Lý do");
    }
}
