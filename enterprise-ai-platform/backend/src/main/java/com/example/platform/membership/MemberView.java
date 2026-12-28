package com.example.platform.membership;

import java.util.UUID;

import com.example.platform.membership.domain.MembershipState;
import com.example.platform.membership.domain.MembershipStatus;
import com.example.platform.membership.domain.Role;

record MemberView(UUID id, UUID userId, String name, String email, Role role, MembershipStatus status) {
    MembershipState state() {
        return new MembershipState(role, status);
    }
}
