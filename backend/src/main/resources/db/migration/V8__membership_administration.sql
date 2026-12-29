-- Pending invitations belong to a verified mailbox, even before a user exists.
-- Acceptance and revocation remove the pending row; audit events survive.
CREATE TABLE organization_invitations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    invited_by UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    email VARCHAR(320) NOT NULL,
    role VARCHAR(30) NOT NULL CHECK (role IN ('ORG_ADMIN', 'MEMBER')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '7 days'),
    UNIQUE (organization_id, email)
);

CREATE INDEX idx_invitation_inbox ON organization_invitations (email, expires_at, id);
CREATE INDEX idx_invitation_org ON organization_invitations (organization_id, expires_at, id);
CREATE INDEX idx_members_org_created ON organization_members (organization_id, created_at, id);

ALTER TABLE organization_invitations ENABLE ROW LEVEL SECURITY;
ALTER TABLE organization_invitations FORCE ROW LEVEL SECURITY;

CREATE POLICY invitation_admin ON organization_invitations
    USING (organization_id = NULLIF(current_setting('app.current_org_id', true), '')::uuid)
    WITH CHECK (organization_id = NULLIF(current_setting('app.current_org_id', true), '')::uuid);

CREATE POLICY invitation_inbox ON organization_invitations FOR SELECT
    USING (email = NULLIF(current_setting('app.invitee_email', true), ''));
CREATE POLICY invitation_accept ON organization_invitations FOR DELETE
    USING (email = NULLIF(current_setting('app.invitee_email', true), ''));

GRANT SELECT, INSERT, DELETE ON organization_invitations TO nexamind_api;
GRANT UPDATE (role, status), DELETE ON organization_members TO nexamind_api;
