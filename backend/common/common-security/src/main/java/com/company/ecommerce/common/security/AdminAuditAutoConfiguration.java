package com.company.ecommerce.common.security;

import com.company.ecommerce.common.outbox.OutboxPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Switches the audit trail on in every servlet service that has an outbox. */
@AutoConfiguration(afterName = "com.company.ecommerce.common.outbox.OutboxAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "com.company.ecommerce.common.outbox.OutboxPublisher")
@ConditionalOnBean(type = "com.company.ecommerce.common.outbox.OutboxPublisher")
public class AdminAuditAutoConfiguration {

    @Bean
    public AdminAuditFilter adminAuditFilter(OutboxPublisher publisher,
                                             PlatformTransactionManager transactionManager,
                                             @Value("${spring.application.name:unknown}") String service) {
        return new AdminAuditFilter(publisher, new TransactionTemplate(transactionManager), service);
    }
}
