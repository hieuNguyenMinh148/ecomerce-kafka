package com.company.ecommerce.product.controller;

import com.company.ecommerce.common.security.ResourceServerSecurityAutoConfiguration;
import com.company.ecommerce.product.service.CategoryService;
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

@WebMvcTest(CategoryAdminController.class)
@Import(ResourceServerSecurityAutoConfiguration.class)
class CategoryAdminSecurityTest {

    @Autowired MockMvc mvc;
    @MockitoBean CategoryService categoryService;
    @MockitoBean JwtDecoder jwtDecoder;

    private static RequestPostProcessor with(String permission) {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority(permission));
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mvc.perform(get("/api/admin/categories"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void writingNeedsCategoryWrite() throws Exception {
        mvc.perform(post("/api/admin/categories").with(with("product:write"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Shoes\",\"slug\":\"shoes\",\"parentId\":null,\"sortOrder\":1,\"active\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/categories").with(with("category:write"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Shoes\",\"slug\":\"shoes\",\"parentId\":null,\"sortOrder\":1,\"active\":true}"))
                .andExpect(status().isCreated());
    }
}
