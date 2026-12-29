package com.nexamind.organization.infrastructure;

import com.nexamind.organization.application.port.out.OrganizationRepository;
import com.nexamind.organization.domain.OrganizationView;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface JpaOrganizations extends Repository<Organization, UUID>, OrganizationRepository {
    default Slice<OrganizationView> list(UUID userId, Pageable page) {
        return visibleTo(userId, page).map(Organization::view);
    }

    default Optional<OrganizationView> active(UUID id) {
        return findByIdAndStatus(id, "ACTIVE").map(Organization::view);
    }

    default Optional<OrganizationView> rename(UUID id, String name) {
        return findByIdAndStatus(id, "ACTIVE").map(row -> {
            row.rename(name);
            return row.view();
        });
    }

    @Modifying
    @Query(value = """
        INSERT INTO organizations (id, name, slug) VALUES (:id, :name, :slug)
        ON CONFLICT (slug) DO NOTHING
        """, nativeQuery = true)
    int register(UUID id, String name, String slug);

    @Query("""
        select o from Organization o join OrganizationMember m on m.organizationId = o.id
        where m.userId = :userId and m.status = ACTIVE and o.status = 'ACTIVE'
        order by o.name, o.id
        """)
    Slice<Organization> visibleTo(UUID userId, Pageable pageable);

    Optional<Organization> findByIdAndStatus(UUID id, String status);
}
