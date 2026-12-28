package com.example.platform.membership.domain;

import java.util.Objects;

import com.example.platform.shared.Conflict;

public record MembershipState(Role role, MembershipStatus status) {
    public MembershipState {
        Objects.requireNonNull(role);
        Objects.requireNonNull(status);
    }

    public MembershipState change(Role requestedRole, MembershipStatus requestedStatus) {
        if (status == MembershipStatus.INVITED || requestedStatus == MembershipStatus.INVITED) {
            throw new Conflict("Invitation acceptance required");
        }
        return new MembershipState(requestedRole == null ? role : requestedRole,
            requestedStatus == null ? status : requestedStatus);
    }

    public boolean activeAdmin() {
        return role == Role.ORG_ADMIN && status == MembershipStatus.ACTIVE;
    }

    public void requireSuccessor(boolean anotherActiveAdmin) {
        if (activeAdmin() && !anotherActiveAdmin) {
            throw new Conflict("An active administrator must remain");
        }
    }
}
