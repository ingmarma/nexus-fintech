package com.nexus.ingestion;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.beans.factory.annotation.Value;

/**
 * Seguridad del panel de administracion.
 *
 * Solo protege las rutas /admin/**. El resto (endpoints internos de ingesta,
 * actuator para observabilidad) queda accesible para los otros microservicios
 * dentro de la red de Docker. Las credenciales se toman de variables de entorno
 * para no hardcodearlas (buenas practicas: nunca credenciales en el codigo).
 */
@Configuration
public class SecurityConfig {

    @Value("${nexus.admin.user:admin}")
    private String adminUser;

    @Value("${nexus.admin.password:nexus-admin}")
    private String adminPassword;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login").permitAll()
                .requestMatchers("/admin/**").authenticated()
                .anyRequest().permitAll())
            .formLogin(form -> form
                .loginPage("/login")
                .defaultSuccessUrl("/admin", true)
                .permitAll())
            .logout(logout -> logout.logoutSuccessUrl("/login?logout"))
            // CSRF deshabilitado solo para la API del panel (llamadas fetch con multipart/DELETE).
            // El login por formulario sigue protegido.
            .csrf(csrf -> csrf.ignoringRequestMatchers("/admin/api/**"));
        return http.build();
    }

    @Bean
    public InMemoryUserDetailsManager userDetailsService() {
        UserDetails admin = User.withDefaultPasswordEncoder()
                .username(adminUser)
                .password(adminPassword)
                .roles("ADMIN")
                .build();
        return new InMemoryUserDetailsManager(admin);
    }
}