package com.nexamind.organization.application.port.in;

import com.nexamind.organization.domain.OrganizationView;
import com.nexamind.shared.Results;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

public interface Organizations {
    OrganizationView create(String name, String slug);
    Results<OrganizationView> list(Pageable page);
    OrganizationView get(UUID id);
    OrganizationView rename(UUID id, String name);
}
