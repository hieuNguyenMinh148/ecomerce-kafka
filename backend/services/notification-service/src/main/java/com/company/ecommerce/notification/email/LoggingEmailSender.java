package com.company.ecommerce.notification.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development adapter: "sends" by writing the message to the log. */
@Component
@ConditionalOnProperty(prefix = "app.notification", name = "email-provider", havingValue = "log",
        matchIfMissing = true)
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(EmailMessage message) {
        log.info("E-MAIL to={} subject=\"{}\"\n{}", message.to(), message.subject(), message.body());
    }
}
