package com.example.platform.membership;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import com.example.platform.membership.domain.MembershipStatus;
import com.example.platform.membership.domain.Role;

interface OrganizationMemberRepository extends Repository<OrganizationMember, UUID> {

    OrganizationMember save(OrganizationMember member);

    @Query("""
        select m from OrganizationMember m join Organization o on o.id = m.organizationId
        where o.id = :organizationId and o.status = 'ACTIVE'
          and m.userId = :userId and m.status = :status
        """)
    Optional<OrganizationMember> findByOrganizationIdAndUserIdAndStatus(
        UUID organizationId,
        UUID userId,
        MembershipStatus status
    );

    // Serialize roster changes per organization. Check admin authority again
    // after acquiring the lock, in case another request just revoked it.
    @Query(value = """
        SELECT o.id FROM organizations o
        JOIN organization_members m ON m.organization_id = o.id
        WHERE o.id = :org AND o.status = 'ACTIVE' AND m.user_id = :actor AND m.status = 'ACTIVE'
        FOR UPDATE OF o
        """, nativeQuery = true)
    Optional<UUID> lockOrganization(UUID org, UUID actor);

    String MEMBER_VIEW = """
        select new com.example.platform.membership.MemberView(m.id, u.id, u.name, u.email, m.role, m.status)
        from OrganizationMember m join User u on u.id = m.userId
        where m.organizationId = :org
        """;

    @Query(MEMBER_VIEW + " order by m.createdAt, m.id")
    Slice<MemberView> listMembers(UUID org, Pageable page);

    @Query(MEMBER_VIEW + " and m.id = :id")
    Optional<MemberView> member(UUID org, UUID id);

    @Query("""
        select count(m) > 0 from OrganizationMember m join User u on u.id = m.userId
        where m.organizationId = :org and u.email = :email
        """)
    boolean hasMember(UUID org, String email);

    @Query("""
        select count(m) > 0 from OrganizationMember m
        where m.organizationId = :org and m.id <> :id and m.role = ORG_ADMIN and m.status = ACTIVE
        """)
    boolean hasOtherActiveAdmin(UUID org, UUID id);

    @Modifying
    @Query("""
        update OrganizationMember m set m.role = :role, m.status = :status
        where m.organizationId = :org and m.id = :id
        """)
    int updateMember(UUID org, UUID id, Role role, MembershipStatus status);

    @Modifying
    @Query("delete from OrganizationMember m where m.organizationId = :org and m.id = :id")
    int removeMember(UUID org, UUID id);
}
