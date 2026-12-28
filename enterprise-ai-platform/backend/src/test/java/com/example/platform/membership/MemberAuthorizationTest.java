package com.example.platform.membership;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.platform.membership.domain.MembershipStatus;
import com.example.platform.membership.domain.Role;
import com.example.platform.shared.PermissionDenied;
import com.example.platform.shared.ResourceUnavailable;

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
        OrganizationMember member = OrganizationMember.active(organizationId, userId, Role.MEMBER);

        when(memberships.findByOrganizationIdAndUserIdAndStatus(organizationId, userId, MembershipStatus.ACTIVE))
            .thenReturn(Optional.of(member));

        service.requireActiveMembership(organizationId, userId);
        verify(tenant).setTenant(organizationId, userId);
    }

    @Test
    void requireActiveMembershipThrowsWhenUserHasNoActiveMembership() {
        UUID organizationId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(memberships.findByOrganizationIdAndUserIdAndStatus(organizationId, userId, MembershipStatus.ACTIVE))
            .thenReturn(Optional.empty());

        assertThrows(ResourceUnavailable.class, () -> service.requireActiveMembership(organizationId, userId));
        verifyNoInteractions(tenant);
    }

    @Test
    void deniedAdminActionNeverEstablishesTenantContext() {
        UUID org = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        when(memberships.findByOrganizationIdAndUserIdAndStatus(org, actor, MembershipStatus.ACTIVE))
            .thenReturn(Optional.of(OrganizationMember.active(org, actor, Role.MEMBER)));
        assertThrows(PermissionDenied.class, () -> service.requireAdmin(org, actor));
        verifyNoInteractions(tenant);
    }
}
