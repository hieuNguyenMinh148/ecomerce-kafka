package com.company.ecommerce.order.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.order.repository.OrderStatsRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderStatsController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class OrderStatsSecurityTest {

    private static final String URL = "/api/admin/orders/stats";

    @Autowired MockMvc mvc;
    @MockitoBean OrderStatsRepository stats;
    @MockitoBean JwtDecoder jwtDecoder;

    @Test
    void shoppersCannotSeeRevenue() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).with(jwt())).andExpect(status().isForbidden());
        verifyNoInteractions(stats);

        mvc.perform(get(URL).with(jwt().authorities(new SimpleGrantedAuthority("order:read:any"))))
                .andExpect(status().isOk());
        verify(stats).stats(any(), any(), any());
    }
}
