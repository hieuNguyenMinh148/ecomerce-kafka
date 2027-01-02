package com.company.ecommerce.user.controller;

import com.company.ecommerce.user.security.JwtKeyService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Publishes the public verification keys so every other service and the gateway can validate tokens. */
@RestController
public class JwksController {

    private final JwtKeyService keys;

    public JwksController(JwtKeyService keys) {
        this.keys = keys;
    }

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return keys.jwks();
    }
}
