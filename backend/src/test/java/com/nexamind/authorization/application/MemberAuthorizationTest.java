package com.nexamind.authorization.application;

import com.nexamind.authorization.application.port.out.OrganizationMemberRepository;
import com.nexamind.authorization.application.port.out.TenantContext;
import com.nexamind.authorization.domain.Role;
import com.nexamind.shared.PermissionDenied;
import com.nexamind.shared.ResourceUnavailable;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MemberAuthorizationTest {

    @Mock
    private OrganizationMemberRepository memberships;

    @Mock
    private TenantContext tenant;

    @InjectMocks
    private MemberAuthorization service;

    @Test
    void activeMemberCanEnterTheTenant() {
        UUID organizationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(memberships.activeRole(organizationId, userId)).thenReturn(Optional.of(Role.MEMBER));

        service.requireActiveMembership(organizationId, userId);
        verify(tenant).setTenant(organizationId, userId);
    }

    @Test
    void requireActiveMembershipThrowsWhenUserHasNoActiveMembership() {
        UUID organizationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(memberships.activeRole(organizationId, userId))
            .thenReturn(Optional.empty());

        assertThrows(ResourceUnavailable.class, () -> service.requireActiveMembership(organizationId, userId));
        verifyNoInteractions(tenant);
    }

    @Test
    void deniedAdminActionNeverEstablishesTenantContext() {
        UUID org = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        when(memberships.activeRole(org, actor)).thenReturn(Optional.of(Role.MEMBER));
        assertThrows(PermissionDenied.class, () -> service.requireAdmin(org, actor));
        verifyNoInteractions(tenant);
    }
}
