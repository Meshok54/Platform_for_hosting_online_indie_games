package ru.vlsu.myng.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;
import ru.vlsu.myng.services.MobileAuthService;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Base64;

@Configuration
public class MobileAuthConfig {

    public static final String ISSUER = "myng-mobile";
    public static final String AUTH_PATH = "/api/v1/auth";
    public static final String COLLECTIONS_PATH = "/api/v1/collections";
    public static final String PROFILE_PATH = "/api/v1/profile";
    public static final String DEVELOPER_APPLICATION_PATH = "/developer-application";

    @Bean
    SecretKey mobileJwtKey(@Value("${myng.mobile.jwt.secret:}") String configuredSecret) {
        byte[] key;
        if (configuredSecret.isBlank()) {
            key = new byte[32];
            new SecureRandom().nextBytes(key);
        } else {
            key = Base64.getDecoder().decode(configuredSecret);
            if (key.length < 32) {
                throw new IllegalArgumentException("The mobile JWT key must contain at least 32 bytes");
            }
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    JwtEncoder mobileJwtEncoder(SecretKey mobileJwtKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(mobileJwtKey));
    }

    @Bean
    JwtDecoder mobileJwtDecoder(SecretKey mobileJwtKey) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(mobileJwtKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
        return decoder;
    }

    @Bean
    @Order(2)
    SecurityFilterChain mobileAuthFilterChain(HttpSecurity http, MobileAuthService auth) throws Exception {
        return http
                .securityMatcher(AUTH_PATH + "/**", COLLECTIONS_PATH, COLLECTIONS_PATH + "/**",
                        PROFILE_PATH, PROFILE_PATH + "/**")
                .csrf(csrf -> csrf.disable())
                .requestCache(cache -> cache.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.POST, AUTH_PATH + "/register", AUTH_PATH + "/login").permitAll()
                        .requestMatchers(PROFILE_PATH + DEVELOPER_APPLICATION_PATH).hasRole("USER")
                        .requestMatchers(PROFILE_PATH + "/developer/**").hasRole("DEV")
                        .requestMatchers(PROFILE_PATH + "/moderation/**").hasAnyRole("MOD", "ADMIN")
                        .requestMatchers(PROFILE_PATH + "/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(auth::authenticateToken)))
                .build();
    }
}
