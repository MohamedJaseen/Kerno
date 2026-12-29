package com.nexamind.authorization.application.port.out;

import com.nexamind.authorization.domain.MemberView;
import com.nexamind.authorization.domain.MembershipStatus;
import com.nexamind.authorization.domain.Role;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface OrganizationMemberRepository {
    UUID add(UUID org, UUID user, Role role);
    Optional<Role> activeRole(UUID org, UUID user);
    Optional<UUID> lockOrganization(UUID org, UUID actor);
    Slice<MemberView> listMembers(UUID org, Pageable page);
    Optional<MemberView> member(UUID org, UUID id);
    boolean hasMember(UUID org, String email);
    boolean hasOtherActiveAdmin(UUID org, UUID id);
    int updateMember(UUID org, UUID id, Role role, MembershipStatus status);
    int removeMember(UUID org, UUID id);
}
