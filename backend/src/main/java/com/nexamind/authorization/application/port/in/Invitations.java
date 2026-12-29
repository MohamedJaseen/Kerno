package com.nexamind.authorization.application.port.in;

import com.nexamind.authorization.domain.InvitationView;
import com.nexamind.authorization.domain.MemberView;
import com.nexamind.authorization.domain.Role;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface Invitations {
    Results<InvitationView> outstanding(UUID org, Pageable page);
    InvitationView invite(UUID org, String address, Role role);
    void revoke(UUID org, UUID id);
    Results<InvitationView> inbox(Pageable page);
    MemberView accept(UUID id);
}
