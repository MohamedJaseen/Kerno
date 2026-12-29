package com.nexamind.organization.application.port.out;

import com.nexamind.organization.domain.OrganizationView;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface OrganizationRepository {
    int register(UUID id, String name, String slug);
    Slice<OrganizationView> list(UUID userId, Pageable page);
    Optional<OrganizationView> active(UUID id);
    Optional<OrganizationView> rename(UUID id, String name);
}
