package com.example.commerce.config;

import com.example.commerce.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .cors(Customizer.withDefaults())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                    "/", "/index.html", "/favicon.ico", "/*.js", "/*.css", "/assets/**",
                    "/login", "/register", "/forgot-password", "/reset-password", "/account", "/checkout",
                    "/guest-orders", "/claim-guest-order",
                    "/addresses", "/orders", "/admin/orders", "/admin/fulfillment",
                    "/admin/coupons", "/admin/inventory", "/admin/inventory/history", "/admin/inventory/cycle-counts", "/admin/sales", "/admin/suppliers",
                    "/admin/purchase-orders", "/admin/purchase-orders/invoice-discrepancies",
                    "/admin/notifications", "/admin/shipment-exceptions", "/admin/questions",
                    "/admin/gift-registry", "/wishlist",
                    "/wishlist/shared/*"
                ).permitAll()
                .requestMatchers(HttpMethod.GET, "/products/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/orders/*/receipt").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/categories/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/recommendations/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/store/currency").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/categories").hasRole("ADMIN")
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers("/api/guest-orders/**").permitAll()
                .requestMatchers("/api/shared-wishlists/**").permitAll()
                .requestMatchers("/api/guest-order-claims/complete").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/shipment-tracking/webhook").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/orders/*/payments").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/orders/*/payments").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/payments/webhook").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/products/*/reviews").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/products/*/questions").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/products/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/products/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/products/**").hasRole("ADMIN")
                .requestMatchers("/api/reviews/**").hasRole("ADMIN")
                .requestMatchers("/api/questions/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/coupons/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/inventory/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/purchase-orders/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/suppliers/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/sales/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/orders/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/notifications/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/shipment-exceptions/**").hasRole("ADMIN")
                .requestMatchers("/api/admin/gift-registry/**").hasRole("ADMIN")
                .requestMatchers("/api/wishlist/**").authenticated()
                .requestMatchers(HttpMethod.PATCH, "/api/orders/*/status").hasRole("ADMIN")
                .requestMatchers("/api/orders/**").authenticated()
                .requestMatchers("/api/addresses/**").authenticated()
                .anyRequest().authenticated()
            )
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}