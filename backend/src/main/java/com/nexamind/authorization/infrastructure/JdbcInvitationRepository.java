package com.nexamind.authorization.infrastructure;

import com.nexamind.authorization.application.port.out.InvitationRepository;
import com.nexamind.authorization.domain.InvitationView;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcInvitationRepository implements InvitationRepository {
    private static final String PENDING = """
        SELECT i.id, i.organization_id, o.name AS organization_name, i.email, i.role, i.expires_at
        FROM organization_invitations i JOIN organizations o ON o.id = i.organization_id
        WHERE o.status = 'ACTIVE' AND i.expires_at > statement_timestamp()
        """;
    private static final String PAGE = " ORDER BY i.expires_at, i.id LIMIT ? OFFSET ?";

    private final JdbcClient jdbc;

    JdbcInvitationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Slice<InvitationView> inbox(String email, Pageable page) {
        return list(PENDING + " AND i.email = ?" + PAGE, email, page);
    }

    @Override
    public Slice<InvitationView> outstanding(UUID org, Pageable page) {
        return list(PENDING + " AND i.organization_id = ?" + PAGE, org, page);
    }

    private Slice<InvitationView> list(String sql, Object scope, Pageable page) {
        int size = page.getPageSize();
        List<InvitationView> rows = jdbc.sql(sql).params(scope, size + 1, page.getOffset())
            .query(InvitationView.class).list();
        return new SliceImpl<>(rows.subList(0, Math.min(rows.size(), size)), page, rows.size() > size);
    }

    @Override
    public Optional<InvitationView> create(UUID org, UUID actor, String email, String role) {
        jdbc.sql("""
            DELETE FROM organization_invitations
            WHERE organization_id = ? AND email = ? AND expires_at <= statement_timestamp()
            """).params(org, email).update();
        return jdbc.sql("""
            INSERT INTO organization_invitations (organization_id, invited_by, email, role)
            VALUES (?, ?, ?, ?) ON CONFLICT (organization_id, email) DO NOTHING
            RETURNING id, organization_id, (SELECT name FROM organizations WHERE id = ?) AS organization_name,
                      email, role, expires_at
            """).params(org, actor, email, role, org).query(InvitationView.class).optional();
    }

    @Override
    public Optional<InvitationView> lockOrganizationForInvitee(UUID id, String email) {
        return jdbc.sql(PENDING + " AND i.id = ? AND i.email = ? FOR UPDATE OF o")
            .params(id, email).query(InvitationView.class).optional();
    }

    @Override
    public boolean consume(UUID org, UUID id, String email) {
        // Repeat the check after waiting for an organization lock: a different
        // transaction may have revoked or consumed this invitation meanwhile.
        return jdbc.sql("""
            DELETE FROM organization_invitations WHERE organization_id = ? AND id = ?
            AND email = ? AND expires_at > statement_timestamp()
            """).params(org, id, email).update() == 1;
    }

    @Override
    public boolean revoke(UUID org, UUID id) {
        return jdbc.sql("DELETE FROM organization_invitations WHERE organization_id = ? AND id = ?")
            .params(org, id).update() == 1;
    }

    @Override
    public void revokeAndAuditByInviter(UUID org, UUID actor, UUID inviter) {
        jdbc.sql("""
            WITH revoked AS (
                DELETE FROM organization_invitations WHERE organization_id = ? AND invited_by = ?
                RETURNING organization_id, id
            )
            INSERT INTO audit_logs(organization_id,actor_id,action,resource_type,resource_id)
            SELECT organization_id,?,'INVITATION_REVOKED','INVITATION',id FROM revoked
            """).params(org, inviter, actor).update();
    }
}
