package com.nexamind.identity.infrastructure;

import com.nexamind.identity.application.port.out.IdentityProvider;
import com.nexamind.shared.PermissionDenied;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
class JwtIdentityProvider implements IdentityProvider {
    private final HttpServletRequest request;

    JwtIdentityProvider(HttpServletRequest request) {
        this.request = request;
    }

    @Override
    public Identity current() {
        if (!(request.getUserPrincipal() instanceof JwtAuthenticationToken auth) || !auth.isAuthenticated()) {
            throw new PermissionDenied("Authenticated identity required");
        }
        var token = auth.getToken();
        return new Identity(token.getClaimAsString("iss"), token.getSubject(), token.getClaimAsString("email"),
            Boolean.TRUE.equals(token.getClaim("email_verified")), token.getClaimAsString("name"));
    }
}
