package com.company.ecommerce.notification.email;

import com.company.ecommerce.notification.config.NotificationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.UUID;

/** Vietnamese e-mail texts. Each method returns subject and body; the recipient is added by the caller. */
@Component
public class EmailTemplates {

    public record Content(String subject, String body) {
    }

    private static final Locale VIETNAM = Locale.forLanguageTag("vi-VN");

    private final NotificationProperties properties;

    public EmailTemplates(NotificationProperties properties) {
        this.properties = properties;
    }

    public Content welcome(String name) {
        return new Content("Chào mừng bạn đến với cửa hàng",
                greeting(name) + "Tài khoản của bạn đã được tạo thành công. Chúc bạn mua sắm vui vẻ!");
    }

    /** The link carries a secret token: this text must never be stored or logged by the caller. */
    public Content passwordReset(String name, String token) {
        String link = properties.getFrontendUrl() + "/reset-password?token=" + token;
        return new Content("Đặt lại mật khẩu",
                greeting(name) + "Bạn vừa yêu cầu đặt lại mật khẩu. Mở liên kết sau trong vòng 30 phút:\n\n"
                        + link + "\n\nNếu không phải bạn yêu cầu, hãy bỏ qua email này.");
    }

    public Content orderConfirmed(String name, UUID orderId, BigDecimal total, String currency) {
        return new Content("Đơn hàng " + ref(orderId) + " đã được xác nhận",
                greeting(name) + "Đơn hàng " + ref(orderId) + " đã được xác nhận. Tổng thanh toán: "
                        + money(total, currency) + ". Chúng tôi sẽ thông báo khi đơn được giao cho đơn vị vận chuyển.");
    }

    public Content orderCancelled(String name, UUID orderId, String reason) {
        return new Content("Đơn hàng " + ref(orderId) + " đã bị hủy",
                greeting(name) + "Đơn hàng " + ref(orderId) + " đã bị hủy."
                        + (reason == null || reason.isBlank() ? "" : " Lý do: " + reason + ".")
                        + " Nếu bạn đã thanh toán, số tiền sẽ được hoàn lại.");
    }

    public Content orderDelivered(String name, UUID orderId) {
        return new Content("Đơn hàng " + ref(orderId) + " đã được giao",
                greeting(name) + "Đơn hàng " + ref(orderId) + " đã được giao thành công. Cảm ơn bạn đã mua hàng!");
    }

    public Content paymentSucceeded(String name, UUID orderId, BigDecimal amount, String currency) {
        return new Content("Đã nhận thanh toán cho đơn hàng " + ref(orderId),
                greeting(name) + "Chúng tôi đã nhận " + money(amount, currency) + " cho đơn hàng " + ref(orderId) + ".");
    }

    public Content paymentFailed(String name, UUID orderId, String reason) {
        return new Content("Thanh toán đơn hàng " + ref(orderId) + " không thành công",
                greeting(name) + "Thanh toán cho đơn hàng " + ref(orderId) + " không thành công"
                        + (reason == null || reason.isBlank() ? "" : " (" + reason + ")")
                        + ". Bạn có thể đặt lại đơn hàng.");
    }

    public Content paymentRefunded(String name, UUID orderId) {
        return new Content("Đã hoàn tiền cho đơn hàng " + ref(orderId),
                greeting(name) + "Chúng tôi đã hoàn tiền cho đơn hàng " + ref(orderId)
                        + ". Thời gian tiền về tài khoản phụ thuộc vào ngân hàng của bạn.");
    }

    public Content shipmentCreated(String name, UUID orderId, String trackingNumber) {
        return new Content("Đơn hàng " + ref(orderId) + " đang được chuẩn bị giao",
                greeting(name) + "Vận đơn của đơn hàng " + ref(orderId) + " đã được tạo. Mã theo dõi: "
                        + trackingNumber + ".");
    }

    public Content shipmentUpdated(String name, UUID orderId, String status, String trackingNumber) {
        String text = switch (status) {
            case "PICKED_UP" -> "đã được đơn vị vận chuyển lấy hàng";
            case "OUT_FOR_DELIVERY" -> "đang trên đường giao đến bạn";
            case "DELIVERY_FAILED" -> "giao chưa thành công, đơn vị vận chuyển sẽ liên hệ lại";
            default -> "có cập nhật vận chuyển mới";
        };
        return new Content("Cập nhật giao hàng cho đơn " + ref(orderId),
                greeting(name) + "Đơn hàng " + ref(orderId) + " " + text + ". Mã theo dõi: " + trackingNumber + ".");
    }

    /** Short, readable order reference, for example {@code #1A2B3C4D}. */
    public static String ref(UUID orderId) {
        return "#" + orderId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private static String greeting(String name) {
        return name == null || name.isBlank() ? "Xin chào,\n\n" : "Xin chào " + name + ",\n\n";
    }

    private static String money(BigDecimal amount, String currency) {
        return NumberFormat.getInstance(VIETNAM).format(amount) + " " + currency;
    }
}
