package com.company.ecommerce.product.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.product.service.ProductService;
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

@WebMvcTest(ProductAdminController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class ProductAdminSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean ProductService productService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/products"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void catalogChangesNeedProductWrite() throws Exception {
        mvc.perform(post("/api/admin/products").with(with("category:write"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sku\":\"SKU-1\",\"name\":\"Name\",\"price\":100,\"currency\":\"VND\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/products/" + UUID.randomUUID()).with(with("category:write")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/products").with(with("product:write"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sku\":\"SKU-1\",\"name\":\"Name\",\"price\":100,\"currency\":\"VND\"}"))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/admin/products/" + UUID.randomUUID()).with(with("product:write")))
                .andExpect(status().isNoContent());
    }
}
