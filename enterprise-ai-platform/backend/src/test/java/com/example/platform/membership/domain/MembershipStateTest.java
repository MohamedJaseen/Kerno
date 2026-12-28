package com.example.platform.membership.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.example.platform.shared.Conflict;

class MembershipStateTest {
    @Test
    void changingRoleDoesNotReactivateSuspendedMembers() {
        var suspended = new MembershipState(Role.MEMBER, MembershipStatus.SUSPENDED);
        var promoted = suspended.change(Role.ORG_ADMIN, null);
        assertThat(promoted.activeAdmin()).isFalse();
        assertThat(promoted.change(null, MembershipStatus.ACTIVE).activeAdmin()).isTrue();
    }

    @Test
    void statusPatchCannotBypassInvitationAcceptance() {
        var invited = new MembershipState(Role.MEMBER, MembershipStatus.INVITED);
        assertThatThrownBy(() -> invited.change(Role.ORG_ADMIN, MembershipStatus.ACTIVE))
            .isInstanceOf(Conflict.class);
    }

    @Test
    void onlyAnActiveAdminNeedsASuccessor() {
        var admin = new MembershipState(Role.ORG_ADMIN, MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> admin.requireSuccessor(false)).isInstanceOf(Conflict.class);
        admin.requireSuccessor(true);
        admin.change(Role.MEMBER, null).requireSuccessor(false);
    }
}
