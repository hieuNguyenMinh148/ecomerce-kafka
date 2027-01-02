package com.company.ecommerce.notification.email;

/**
 * Port for sending e-mail. Adapters: {@link LoggingEmailSender} (development), {@link SmtpEmailSender}
 * (SMTP, for example the Amazon SES SMTP endpoint). An external API (SES API, SendGrid) is one more implementation.
 * Implementations throw a runtime exception when the message could not be handed over.
 */
public interface EmailSender {

    void send(EmailMessage message);
}
