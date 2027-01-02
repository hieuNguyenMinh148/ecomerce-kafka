package com.company.ecommerce.user.audit;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuditController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class AuditSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean AuditRepository audit;
    @MockitoBean JwtDecoder jwtDecoder;

    @Test
    void onlyAuditReadMaySeeTheTrail() throws Exception {
        mvc.perform(get("/api/admin/audit")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/audit").with(jwt())).andExpect(status().isForbidden());
        verifyNoInteractions(audit);

        mvc.perform(get("/api/admin/audit").with(jwt().authorities(new SimpleGrantedAuthority("audit:read"))))
                .andExpect(status().isOk());
    }
}
