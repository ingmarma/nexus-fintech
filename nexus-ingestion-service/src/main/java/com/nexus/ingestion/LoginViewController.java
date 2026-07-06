package com.nexus.ingestion;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Sirve la pagina de login personalizada (reemplaza la pantalla por defecto
 * de Spring Security).
 */
@Controller
public class LoginViewController {

    @GetMapping("/login")
    public String login() {
        return "login";  // templates/login.html
    }
}
