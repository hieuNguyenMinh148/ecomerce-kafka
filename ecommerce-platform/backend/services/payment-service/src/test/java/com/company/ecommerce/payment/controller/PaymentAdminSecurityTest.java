package com.company.ecommerce.payment.controller;

import com.company.ecommerce.payment.service.PaymentQueryService;
import com.company.ecommerce.payment.service.PaymentService;
import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentAdminController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class PaymentAdminSecurityTest {

    private static final String REFUND = "/api/admin/payments/" + UUID.randomUUID() + "/refund";
    private static final String BODY = "{\"reason\":\"test\"}";

    @Autowired MockMvc mvc;
    @MockitoBean PaymentQueryService queries;
    @MockitoBean PaymentService paymentService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/payments")).andExpect(status().isUnauthorized());
    }

    @Test
    void readingNeedsPaymentRead() throws Exception {
        mvc.perform(get("/api/admin/payments").with(with("order:read:any"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/payments").with(with("payment:read"))).andExpect(status().isOk());
    }

    @Test
    void readPermissionCannotRefund() throws Exception {
        mvc.perform(post(REFUND).with(with("payment:read")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        mvc.perform(post(REFUND).with(with("payment:refund")).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isAccepted());
    }
}
