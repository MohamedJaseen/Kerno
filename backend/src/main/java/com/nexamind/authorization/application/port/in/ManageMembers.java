package com.nexamind.authorization.application.port.in;

import com.nexamind.authorization.domain.MemberView;
import com.nexamind.authorization.domain.MembershipStatus;
import com.nexamind.authorization.domain.Role;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface ManageMembers {
    Results<MemberView> list(UUID org, Pageable page);
    MemberView update(UUID org, UUID id, Role role, MembershipStatus status);
    void remove(UUID org, UUID id);
}
