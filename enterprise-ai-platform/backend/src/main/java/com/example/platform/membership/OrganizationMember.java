package com.example.platform.membership;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import com.example.platform.membership.domain.MembershipStatus;
import com.example.platform.membership.domain.Role;

@Entity
@Table(
    name = "organization_members",
    uniqueConstraints = @UniqueConstraint(columnNames = {"organization_id", "user_id"})
)
class OrganizationMember {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MembershipStatus status;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public OrganizationMember() {
    }

    static OrganizationMember active(UUID organizationId, UUID userId, Role role) {
        OrganizationMember member = new OrganizationMember();
        member.organizationId = organizationId;
        member.userId = userId;
        member.role = role;
        member.status = MembershipStatus.ACTIVE;
        member.createdAt = OffsetDateTime.now();
        return member;
    }

    public UUID getId() {
        return id;
    }

    public Role getRole() {
        return role;
    }
}
