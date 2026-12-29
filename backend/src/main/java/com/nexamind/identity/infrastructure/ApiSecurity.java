package com.nexamind.identity.infrastructure;

import jakarta.servlet.DispatcherType;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class ApiSecurity {

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        // Credentials are accepted only in the Authorization header, never in cookies.
        return http
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                .requestMatchers("/api/v1/**").authenticated()
                .anyRequest().denyAll())
            .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()))
            .build();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${nexamind.auth.issuer}") String issuer,
                          @Value("${nexamind.auth.jwk-set-uri}") String keys,
                          @Value("${nexamind.auth.audience}") String audience,
                          @Value("${DEMO_PUBLIC_KEY:}") String demoKey) throws java.security.GeneralSecurityException {
        NimbusJwtDecoder decoder;
        if (issuer.isBlank() || keys.isBlank() || audience.isBlank()) {
            throw new IllegalArgumentException("OIDC issuer, JWKS endpoint and audience are required");
        }
        if (!demoKey.isBlank()) {
            if (!issuer.equals("http://localhost/nexamind-demo")) {
                throw new IllegalArgumentException("Demo keys require the local demo issuer");
            }
            var spec = new X509EncodedKeySpec(Base64.getDecoder().decode(demoKey));
            var rsa = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(spec);
            decoder = NimbusJwtDecoder.withPublicKey(rsa).build();
        } else {
            decoder = NimbusJwtDecoder.withJwkSetUri(keys).build();
        }
        JwtTimestampValidator timestamps = new JwtTimestampValidator();
        timestamps.setAllowEmptyExpiryClaim(false);
        decoder.setJwtValidator(JwtValidators.createDefaultWithValidators(List.of(
            timestamps, new JwtIssuerValidator(issuer), new JwtAudienceValidator(audience),
            new JwtClaimValidator<String>("sub", sub -> sub != null && !sub.isBlank() && sub.length() <= 255)
        )));
        return decoder;
    }
}
