package com.nexamind.authorization.infrastructure;

import com.nexamind.authorization.application.port.out.TenantContext;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class PostgresTenantContext implements TenantContext {

    private final EntityManager entityManager;

    PostgresTenantContext(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void setTenant(UUID authorizedOrganizationId, UUID actorId) {
        entityManager
            .createNativeQuery("""
                SELECT set_config('app.current_org_id', :tenantId, true),
                       set_config('app.current_user_id', :actor, true)
                """)
            .setParameter("tenantId", authorizedOrganizationId.toString())
            .setParameter("actor", actorId.toString())
            .getSingleResult();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void setInvitee(String verifiedEmail) {
        entityManager
            .createNativeQuery("SELECT set_config('app.invitee_email', :email, true)")
            .setParameter("email", verifiedEmail)
            .getSingleResult();
    }
}
