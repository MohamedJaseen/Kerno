package com.nexamind;

import com.nexamind.audit.application.port.out.AuditLogPort;
import com.nexamind.authorization.application.port.out.TenantContext;
import com.nexamind.conversation.application.port.out.ConversationStore;
import com.nexamind.document.application.port.in.AuthorizedCorpus.Scope;
import com.nexamind.retrieval.domain.Answer;
import com.nexamind.shared.Conflict;
import com.nexamind.shared.ResourceUnavailable;
import com.nexamind.ingestion.application.port.out.OutboxRepository;
import com.nexamind.audit.infrastructure.AuditLogContract;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.datasource.hikari.maximum-pool-size=2", "management.server.port=0"})
class TenantApiTest implements AuditLogContract {
    private static final String ORGS = "/api/v1/organizations";
    private static final String BASES = "/api/v1/knowledge-bases";
    private static final String INBOX = "/api/v1/invitations";
    private static final String DB_PASSWORD = UUID.randomUUID().toString();
    private static final TestIssuer issuer = new TestIssuer();

    @Container
    static final PostgreSQLContainer db = new PostgreSQLContainer(
        DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"))
        .withEnv("API_DB_PASSWORD", DB_PASSWORD)
        .withCopyFileToContainer(MountableFile.forHostPath("../infrastructure/docker/create-api-role.sql"),
            "/docker-entrypoint-initdb.d/01-create-api-role.sql");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry props) {
        props.add("spring.datasource.url", db::getJdbcUrl);
        props.add("spring.flyway.url", db::getJdbcUrl);
        props.add("API_DB_PASSWORD", () -> DB_PASSWORD);
        props.add("POSTGRES_USER", db::getUsername);
        props.add("POSTGRES_PASSWORD", db::getPassword);
        props.add("OIDC_ISSUER", issuer::url);
        props.add("OIDC_JWKS_URI", () -> issuer.url() + "/keys");
        props.add("OIDC_AUDIENCE", () -> "nexamind-api");
    }

    @AfterAll
    static void closeIssuer() {
        issuer.close();
    }

    @LocalServerPort int port;
    @LocalManagementPort int managementPort;
    @Autowired DataSource dataSource;
    @Autowired AuditLogPort audit;
    @Autowired OutboxRepository outbox;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ConversationStore chats;
    @Autowired TenantContext tenantContext;
    private final JdbcTemplate owner = new JdbcTemplate(new DriverManagerDataSource(
        db.getJdbcUrl(), db.getUsername(), db.getPassword()));
    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = new JsonMapper();

    @Test
    void exhaustedDeliveriesStayDurableAndStopDispatching() {
        UUID event = UUID.randomUUID();
        owner.update("""
            INSERT INTO document_outbox(id, organization_id, document_id, job_id, attempts)
            VALUES (?, ?, ?, ?, 7)
            """, event, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                assertThat(outbox.lockNext().orElseThrow().id()).isEqualTo(event);
                outbox.retry(event);
            });
            owner.update("UPDATE document_outbox SET next_attempt=now() WHERE id=?", event);
            assertThat(outbox.lockNext()).isEmpty();
            assertThat(owner.queryForObject("SELECT attempts FROM document_outbox WHERE id=? AND exhausted_at IS NOT NULL",
                Integer.class, event)).isEqualTo(8);
        } finally {
            owner.update("DELETE FROM document_outbox WHERE id=?", event);
        }
    }

    @Override
    public AuditLogPort auditLog() {
        return audit;
    }

    @Override
    public Event newEvent() throws Exception {
        String slug = "audit-" + UUID.randomUUID();
        UUID org = UUID.fromString(createOrg(issuer.token(slug), slug));
        UUID actor = owner.queryForObject("SELECT user_id FROM organization_members WHERE organization_id=?",
            UUID.class, org);
        return new Event(org, actor, "MEMBER_JOINED", "MEMBERSHIP", UUID.randomUUID());
    }

    @Override
    public void inTransaction(Runnable work, boolean rollback) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            work.run();
            if (rollback) status.setRollbackOnly();
        });
    }

    @Override
    public List<Event> eventsFor(UUID resourceId) {
        return owner.query("""
            SELECT organization_id, actor_id, action, resource_type, resource_id FROM audit_logs
            WHERE resource_id = ?
            """, (row, index) -> new Event(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                row.getString(3), row.getString(4), row.getObject(5, UUID.class)), resourceId);
    }

    @Test
    void isolatesManagementFromTheApi() throws Exception {
        assertThat(managementPort).isNotEqualTo(port);
        HttpRequest probe = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + managementPort + "/actuator/health"))
            .GET().build();
        var health = http.send(probe, HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(json.readTree(health.body()).get("status").asString()).isEqualTo("UP");
        request("GET", "/actuator/health", null, null, null, 404);
        request("GET", "/actuator/env", issuer.token("test"), null, null, 403);
    }

    @Test
    void authenticatesSignedAccessTokens() throws Exception {
        request("GET", ORGS, null, null, null, 401);
        request("GET", ORGS, issuer.sign(issuer.claims("test").issuer("https://other.example")), null, null, 401);
        request("GET", ORGS, issuer.sign(issuer.claims("test").audience("other")), null, null, 401);
        request("GET", ORGS, issuer.sign(issuer.claims("test").subject(" ")), null, null, 401);
        request("GET", ORGS, issuer.sign(issuer.claims("test").expirationTime(null)), null, null, 401);
        request("GET", ORGS, issuer.sign(issuer.claims("test").expirationTime(Date.from(Instant.EPOCH))), null, null, 401);
        assertThat(request("GET", ORGS, issuer.token("new"), null, null, 200).get("items").size()).isZero();
    }

    @Test
    void registrationIsAtomicAndNeverLinksAccountsByEmail() throws Exception {
        String body = """
            {"name":"Northwind","slug":"northwind"}
            """;
        request("POST", ORGS, issuer.sign(issuer.claims("signup").claim("email_verified", false)), null, body, 403);
        String token = issuer.token("signup");
        String id = request("POST", ORGS, token, null, body, 201).get("id").asString();
        request("POST", ORGS, issuer.token("another"), null, body, 409);
        assertThat(owner.queryForObject("SELECT count(*) FROM users WHERE identity_provider_id='another'",
            Integer.class)).isZero();
        String sameEmail = issuer.sign(issuer.claims("separate").claim("email", "signup@example.org"));
        request("POST", ORGS, sameEmail, null, body.replace("northwind", "separate"), 409);
        request("GET", ORGS + "/" + id, sameEmail, null, null, 404);
        request("PATCH", ORGS + "/" + id, token, null, "{\"name\":\"New name\"}", 200);
        assertThat(request("GET", ORGS + "/" + id, token, null, null, 200).get("name").asString())
            .isEqualTo("New name");
        assertThat(owner.queryForList("SELECT action FROM audit_logs WHERE organization_id=?", String.class,
            UUID.fromString(id))).containsExactlyInAnyOrder("ORGANIZATION_CREATED", "ORGANIZATION_RENAMED");
    }

    @Test
    void validatesInputsAndPaginates() throws Exception {
        String token = issuer.token("pages");
        request("POST", ORGS, token, null, "{\"name\":\" \",\"slug\":\"Bad Slug\"}", 400);
        request("POST", ORGS, token, null, "{\"name\":\"test\",\"slug\":\"test\",\"role\":\"ORG_ADMIN\"}", 400);
        request("GET", ORGS + "?size=101", token, null, null, 400);
        request("GET", BASES, token, null, null, 400);
        String org = createOrg(token, "pages-a");
        createOrg(token, "pages-b");
        assertThat(request("GET", ORGS + "?size=1", token, null, null, 200).get("hasNext").asBoolean()).isTrue();
        assertThat(request("GET", ORGS + "?page=1&size=1", token, null, null, 200).get("hasNext").asBoolean()).isFalse();
        request("POST", BASES, token, org, "{\"name\":\" \"}", 400);
        request("POST", BASES, token, org, "{\"name\":\"KB\",\"organizationId\":\"other\"}", 400);
    }

    @Test
    void keepsKnowledgeBasesIsolatedEvenWhenCallerBelongsToBothOrganizations() throws Exception {
        String token = issuer.token("alice");
        String other = issuer.token("bob");
        String a = createOrg(token, "alpha");
        String b = createOrg(token, "beta");
        createOrg(other, "gamma");
        String id = createBase(token, a);
        String path = BASES + "/" + id;
        assertThat(request("GET", ORGS, other, null, null, 200).get("items").size()).isOne();
        request("GET", ORGS + "/" + a, other, null, null, 404);
        request("GET", BASES, other, a, null, 404);
        request("GET", path, other, a, null, 404);
        assertThat(request("GET", BASES, token, b, null, 200).get("items").size()).isZero();
        request("GET", path, token, b, null, 404);
        request("PATCH", path, token, b, "{\"name\":\"wrong\"}", 404);
        request("DELETE", path, token, b, null, 404);
        request("PATCH", path, token, a, "{}", 400);
        request("PATCH", path, token, a, "{\"description\":\"Internal\"}", 200);
        JsonNode result = request("GET", path, token, a, null, 200);
        assertThat(result.get("description").asString()).isEqualTo("Internal");
        assertThat(result.get("name").asString()).isEqualTo("Guides");
        request("DELETE", path, token, a, null, 204);
        request("GET", path, token, a, null, 404);
        assertThat(owner.queryForList("SELECT action FROM audit_logs WHERE resource_id=?", String.class,
            UUID.fromString(id))).containsExactlyInAnyOrder("KNOWLEDGE_BASE_CREATED", "KNOWLEDGE_BASE_UPDATED",
                "KNOWLEDGE_BASE_DELETED");
    }

    @Test
    void rechecksRolesAndStatusesOnEachRequest() throws Exception {
        String token = issuer.token("member");
        String org = createOrg(token, "role-test");
        UUID id = UUID.fromString(org);
        String base = createBase(token, org);
        owner.update("UPDATE organization_members SET role='MEMBER' WHERE organization_id=?", id);
        request("GET", BASES + "/" + base, token, org, null, 200);
        request("PATCH", ORGS + "/" + org, token, null, "{\"name\":\"new\"}", 403);
        request("POST", BASES, token, org, "{\"name\":\"New\"}", 403);
        request("DELETE", BASES + "/" + base, token, org, null, 403);
        owner.update("UPDATE organization_members SET status='SUSPENDED' WHERE organization_id=?", id);
        request("GET", BASES, token, org, null, 404);
        owner.update("UPDATE organization_members SET status='ACTIVE' WHERE organization_id=?", id);
        owner.update("UPDATE organizations SET status='SUSPENDED' WHERE id=?", id);
        request("GET", BASES, token, org, null, 404);
        assertThat(request("GET", ORGS, token, null, null, 200).get("items").size()).isZero();
    }

    @Test
    void threadsKeepVerifiedExcerptsAndRejectStaleOrForeignWrites() throws Exception {
        String token = issuer.token("chat-owner");
        UUID org = UUID.fromString(createOrg(token, "chat-owner"));
        UUID base = UUID.fromString(createBase(token, org.toString()));
        UUID actor = owner.queryForObject("SELECT user_id FROM organization_members WHERE organization_id=?",
            UUID.class, org);
        UUID doc = owner.queryForObject("""
            INSERT INTO documents(organization_id,knowledge_base_id,filename,object_key,status)
            VALUES (?,?,'Handbook.txt','test/handbook','READY') RETURNING id
            """, UUID.class, org, base);
        UUID chunk = owner.queryForObject("""
            INSERT INTO document_chunks(organization_id,document_id,chunk_index,page_number,content,embedding)
            VALUES (?,?,0,2,'Leave expires in December.',?::vector) RETURNING id
            """, UUID.class, org, doc, "[1" + ",0".repeat(383) + "]");
        var scope = new Scope(org, actor, base, List.of(doc));
        var tx = new TransactionTemplate(transactions);
        var turn = tx.execute(s -> {
            tenantContext.setTenant(org, actor);
            var thread = chats.create(scope, null);
            chats.create(scope, "Other");
            assertThat(chats.list(scope, 10, 0)).hasSize(2);
            return chats.prepare(scope, thread.id());
        });
        var fake = new Answer("July", List.of(new Answer.Citation(doc, chunk, 2, "July", .8, null)), "test", 0, 0);
        assertThatThrownBy(() -> tx.execute(s -> {
            tenantContext.setTenant(org, actor);
            return chats.save(scope, turn, "When?", fake);
        })).isInstanceOf(Conflict.class);
        tx.executeWithoutResult(s -> {
            tenantContext.setTenant(org, actor);
            assertThat(chats.history(scope, turn.id(), 50, 0)).isEmpty();
            var answer = new Answer("December", List.of(
                new Answer.Citation(doc, chunk, 2, "December", .8, "invented.pdf")), "test", 0, 0);
            var saved = chats.save(scope, turn, "When?", answer);
            assertThat(saved.result().citations().getFirst().documentName()).isEqualTo("Handbook.txt");
            assertThat(chats.history(scope, turn.id(), 50, 0).getFirst().citations())
                .isEqualTo(saved.result().citations());
            assertThat(chats.prepare(scope, turn.id()).previousQuestion()).isEqualTo("When?");
            assertThatThrownBy(() -> chats.save(scope, turn, "Again", answer)).isInstanceOf(Conflict.class);
            var other = new Scope(org, UUID.randomUUID(), base, List.of(doc));
            assertThatThrownBy(() -> chats.prepare(other, turn.id())).isInstanceOf(ResourceUnavailable.class);
            assertThatThrownBy(() -> chats.delete(other, turn.id())).isInstanceOf(ResourceUnavailable.class);
            var revoked = new Scope(org, actor, base, List.of());
            assertThat(chats.prepare(revoked, turn.id()).previousQuestion()).isNull();
            assertThat(chats.history(revoked, turn.id(), 50, 0)).hasSize(1);
            chats.delete(scope, turn.id());
        });
        assertThat(owner.queryForObject("SELECT count(*) FROM messages WHERE conversation_id=?",
            Integer.class, turn.id())).isZero();
        assertThat(owner.queryForObject("SELECT count(*) FROM message_citations WHERE chunk_id=?",
            Integer.class, chunk)).isZero();
    }

    @Test
    void vectorStorageEnforcesDimensionsNormDocumentAndTenant() throws Exception {
        String token = issuer.token("vector-storage");
        String org = createOrg(token, "vector-storage");
        UUID tenant = UUID.fromString(org);
        UUID base = UUID.fromString(createBase(token, org));
        UUID document = owner.queryForObject("""
            INSERT INTO documents(organization_id,knowledge_base_id,filename,object_key)
            VALUES (?,?,'Guide.txt','test/vector') RETURNING id
            """, UUID.class, tenant, base);
        String insert = """
            INSERT INTO document_chunks(organization_id,document_id,chunk_index,content,embedding)
            VALUES (?,?,0,'Paid leave',?::vector)
            """;
        String unit = "[1" + ",0".repeat(383) + "]";
        for (String bad : new String[]{"[1,0]", "[0" + ",0".repeat(383) + "]", null}) {
            assertThatThrownBy(() -> owner.update(insert, tenant, document, bad))
                .isInstanceOf(DataAccessException.class);
        }
        assertThatThrownBy(() -> owner.update(insert, UUID.randomUUID(), document, unit))
            .isInstanceOf(DataAccessException.class);
        owner.update(insert, tenant, document, unit);
        assertThatThrownBy(() -> owner.update(insert, tenant, document, unit))
            .isInstanceOf(DataAccessException.class);
        assertThat(owner.queryForObject("SELECT vector_dims(embedding) FROM document_chunks WHERE document_id=?",
            Integer.class, document)).isEqualTo(384);
        owner.update("DELETE FROM documents WHERE organization_id=? AND id=?", tenant, document);
        assertThat(owner.queryForObject("SELECT count(*) FROM document_chunks WHERE document_id=?",
            Integer.class, document)).isZero();
    }

    @Test
    void databaseEnforcesTenantContextAndProtectsNonemptyBases() throws Exception {
        String token = issuer.token("database");
        String org = createOrg(token, "database");
        String base = createBase(token, org);
        UUID id = UUID.fromString(base);
        owner.update("""
            INSERT INTO documents (organization_id, knowledge_base_id, filename, object_key)
            VALUES (?, ?, 'guide.pdf', 'private/guide.pdf')
            """, UUID.fromString(org), id);
        request("DELETE", BASES + "/" + base, token, org, null, 409);
        // Hold the spare connection so both checks reuse the authorized read's connection.
        try (var spare = dataSource.getConnection()) {
            request("GET", BASES + "/" + base, token, org, null, 200);
            JdbcTemplate runtime = new JdbcTemplate(dataSource);
            assertThat(runtime.queryForObject("SELECT count(*) FROM knowledge_bases", Integer.class)).isZero();
            assertThatThrownBy(() -> runtime.update("INSERT INTO knowledge_bases (organization_id, name) VALUES (?, 'x')",
                UUID.fromString(org))).isInstanceOf(DataAccessException.class)
                .rootCause().isInstanceOf(SQLException.class).hasMessageContaining("row-level security");
        }
        assertThat(owner.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_id=?", Integer.class, id)).isOne();
    }

    @Test
    void invitationsRequireTheVerifiedRecipientAndConferNoAccessBeforeAcceptance() throws Exception {
        String admin = issuer.token("manager");
        String guest = issuer.token("guest");
        String other = issuer.token("stranger");
        String org = createOrg(admin, "onboarding");
        String members = ORGS + "/" + org + "/members";
        String invitation = invite(admin, org, "GUEST", "MEMBER");
        String accept = INBOX + "/" + invitation + "/accept";
        assertThat(request("GET", ORGS + "/" + org + "/invitations", admin, null, null, 200)
            .get("items").get(0).get("email").asString()).isEqualTo("guest@example.org");
        request("POST", members, admin, null, inviteBody("guest", "ORG_ADMIN"), 409);
        request("GET", BASES, guest, org, null, 404);
        request("POST", accept, null, null, null, 401);
        request("POST", accept, other, null, null, 404);
        assertThat(request("GET", INBOX, other, null, null, 200).get("items").size()).isZero();
        String unverified = issuer.sign(issuer.claims("guest").claim("email_verified", false));
        request("GET", INBOX, unverified, null, null, 403);
        request("POST", accept, unverified, null, null, 403);
        try (var spare = dataSource.getConnection()) {
            JsonNode pending = request("GET", INBOX, guest, null, null, 200).get("items").get(0);
            assertThat(pending.get("id").asString()).isEqualTo(invitation);
            assertThat(pending.get("organizationName").asString()).isEqualTo("onboarding");
            assertThat(new JdbcTemplate(dataSource).queryForObject(
                "SELECT count(*) FROM organization_invitations", Integer.class)).isZero();
        }
        JsonNode joined = request("POST", accept, guest, null, null, 201);
        assertThat(joined.get("role").asString()).isEqualTo("MEMBER");
        request("POST", accept, guest, null, null, 404);
        request("GET", BASES, guest, org, null, 200);
        request("GET", members, guest, null, null, 403);
        request("POST", members, guest, null, inviteBody("friend", "ORG_ADMIN"), 403);
        request("PATCH", members + "/" + joined.get("id").asString(), guest, null, "{\"role\":\"ORG_ADMIN\"}", 403);
        request("POST", members, admin, null, inviteBody("guest", "MEMBER"), 409);
        assertThat(request("GET", members + "?size=1", admin, null, null, 200).get("hasNext").asBoolean()).isTrue();
        assertThat(owner.queryForList("SELECT action FROM audit_logs WHERE resource_id=?", String.class,
            UUID.fromString(invitation))).containsExactlyInAnyOrder("INVITATION_CREATED", "INVITATION_ACCEPTED");
    }

    @Test
    void failedOnboardingPreservesTheInvitationAndExistingAccountsCanJoinAgain() throws Exception {
        String admin = issuer.token("publisher");
        String invitee = issuer.token("reader");
        String first = createOrg(admin, "publication");
        String second = createOrg(admin, "archive");
        String invitation = invite(admin, first, "reader", "MEMBER");
        String accept = INBOX + "/" + invitation + "/accept";
        String incomplete = issuer.sign(issuer.claims("reader").claim("name", ""));
        request("POST", accept, incomplete, null, null, 403);
        assertThat(owner.queryForList("SELECT action FROM audit_logs WHERE resource_id=?", String.class,
            UUID.fromString(invitation))).containsExactly("INVITATION_CREATED");
        JsonNode firstMember = request("POST", accept, invitee, null, null, 201);
        String next = invite(admin, second, "reader", "ORG_ADMIN");
        JsonNode secondMember = request("POST", INBOX + "/" + next + "/accept", invitee, null, null, 201);
        assertThat(secondMember.get("userId")).isEqualTo(firstMember.get("userId"));
        assertThat(secondMember.get("id")).isNotEqualTo(firstMember.get("id"));
        request("GET", ORGS + "/" + first + "/members", invitee, null, null, 403);
        request("GET", ORGS + "/" + second + "/members", invitee, null, null, 200);
    }

    @Test
    void expiryRevocationAndAccountMismatchProtectTheInbox() throws Exception {
        String admin = issuer.token("sender");
        String recipient = issuer.token("recipient");
        String a = createOrg(admin, "sender-a");
        String b = createOrg(admin, "sender-b");
        createOrg(recipient, "existing-account");
        String id = invite(admin, a, "recipient", "MEMBER");
        String other = invite(admin, b, "recipient", "MEMBER");
        assertThat(request("GET", INBOX + "?size=1", recipient, null, null, 200).get("hasNext").asBoolean()).isTrue();
        String sameEmail = issuer.sign(issuer.claims("different").claim("email", "recipient@example.org"));
        request("GET", INBOX, sameEmail, null, null, 403);
        request("POST", INBOX + "/" + id + "/accept", sameEmail, null, null, 403);
        request("DELETE", ORGS + "/" + b + "/invitations/" + id, admin, null, null, 404);
        request("DELETE", ORGS + "/" + a + "/invitations/" + id, admin, null, null, 204);
        request("POST", INBOX + "/" + id + "/accept", recipient, null, null, 404);
        owner.update("UPDATE organization_invitations SET expires_at = now() WHERE id=?", UUID.fromString(other));
        assertThat(request("GET", INBOX, recipient, null, null, 200).get("items").size()).isZero();
        request("POST", INBOX + "/" + other + "/accept", recipient, null, null, 404);
        String reissued = invite(admin, b, "recipient", "MEMBER");
        assertThat(reissued).isNotEqualTo(other);
        owner.update("UPDATE organizations SET status='SUSPENDED' WHERE id=?", UUID.fromString(b));
        request("POST", INBOX + "/" + reissued + "/accept", recipient, null, null, 404);
        assertThat(request("GET", INBOX, recipient, null, null, 200).get("items").size()).isZero();
    }

    @Test
    void membershipChangesTakeEffectImmediatelyAndStayWithinOneTenant() throws Exception {
        String admin = issuer.token("lead");
        String guest = issuer.token("teammate");
        String org = createOrg(admin, "development");
        String other = createOrg(admin, "operations");
        String invitation = invite(admin, org, "teammate", "MEMBER");
        String member = request("POST", INBOX + "/" + invitation + "/accept", guest, null, null, 201)
            .get("id").asString();
        String path = ORGS + "/" + org + "/members/" + member;
        String wrongOrg = ORGS + "/" + other + "/members/" + member;
        request("PATCH", wrongOrg, admin, null, "{\"role\":\"ORG_ADMIN\"}", 404);
        request("DELETE", wrongOrg, admin, null, null, 404);
        request("PATCH", path, admin, null, "{\"role\":\"ORG_ADMIN\"}", 200);
        createBase(guest, org);
        String pending = invite(guest, org, "visitor", "ORG_ADMIN");
        request("PATCH", path, admin, null, "{\"status\":\"SUSPENDED\"}", 200);
        request("GET", BASES, guest, org, null, 404);
        request("POST", INBOX + "/" + pending + "/accept", issuer.token("visitor"), null, null, 404);
        request("POST", ORGS + "/" + org + "/members", admin, null, inviteBody("teammate", "MEMBER"), 409);
        request("PATCH", path, admin, null, "{\"status\":\"ACTIVE\",\"role\":\"MEMBER\"}", 200);
        request("GET", BASES, guest, org, null, 200);
        request("POST", BASES, guest, org, "{\"name\":\"Forbidden\"}", 403);
        request("DELETE", path, admin, null, null, 204);
        request("GET", BASES, guest, org, null, 404);
        request("DELETE", path, admin, null, null, 404);
        assertThat(owner.queryForList("SELECT action FROM audit_logs WHERE resource_id=?", String.class,
            UUID.fromString(member))).containsExactlyInAnyOrder("MEMBER_JOINED", "MEMBER_PROMOTED",
            "MEMBER_SUSPENDED", "MEMBER_REACTIVATED", "MEMBER_DEMOTED", "MEMBER_REMOVED");
    }

    @Test
    void rejectsInvalidChangesAndPreservesTheLastActiveAdministrator() throws Exception {
        String admin = issuer.token("solo");
        String org = createOrg(admin, "solo-team");
        String members = ORGS + "/" + org + "/members";
        String id = request("GET", members, admin, null, null, 200).get("items").get(0).get("id").asString();
        String path = members + "/" + id;
        request("POST", members, admin, null, inviteBody("user", "PLATFORM_ADMIN"), 400);
        request("POST", members, admin, null, "{\"email\":\"invalid\",\"role\":\"MEMBER\"}", 400);
        request("PATCH", path, admin, null, "{}", 400);
        request("PATCH", path, admin, null, "{\"status\":\"INVITED\"}", 400);
        request("PATCH", path, admin, null, "{\"role\":\"MEMBER\"}", 409);
        request("PATCH", path, admin, null, "{\"status\":\"SUSPENDED\"}", 409);
        request("DELETE", path, admin, null, null, 409);
        request("GET", members, admin, null, null, 200);
        assertThat(owner.queryForObject("SELECT count(*) FROM audit_logs WHERE resource_id=?", Integer.class,
            UUID.fromString(id))).isZero();
    }

    @Test
    void concurrentAcceptanceAndSelfRemovalAreSerialized() throws Exception {
        String primary = issuer.token("firstadmin");
        String secondary = issuer.token("secondadmin");
        String org = createOrg(primary, "concurrent");
        String members = ORGS + "/" + org + "/members";
        String firstId = request("GET", members, primary, null, null, 200).get("items").get(0).get("id").asString();
        String invitation = invite(primary, org, "secondadmin", "ORG_ADMIN");
        String accept = INBOX + "/" + invitation + "/accept";
        var a = sendAsync("POST", accept, secondary);
        var b = sendAsync("POST", accept, secondary);
        List<HttpResponse<String>> responses = List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
        assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 404);
        String secondId = json.readTree(responses.stream().filter(r -> r.statusCode() == 201)
            .findFirst().orElseThrow().body()).get("id").asString();
        var first = sendAsync("DELETE", members + "/" + firstId, primary);
        var second = sendAsync("DELETE", members + "/" + secondId, secondary);
        assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
            .extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(204, 409);
        assertThat(owner.queryForObject("""
            SELECT count(*) FROM organization_members
            WHERE organization_id=? AND role='ORG_ADMIN' AND status='ACTIVE'
            """, Integer.class, UUID.fromString(org))).isOne();
    }

    private CompletableFuture<HttpResponse<String>> sendAsync(String method, String path, String token) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
            .header("Authorization", "Bearer " + token).method(method, HttpRequest.BodyPublishers.noBody()).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
    }

    private String invite(String admin, String org, String subject, String role) throws Exception {
        return request("POST", ORGS + "/" + org + "/members", admin, null, inviteBody(subject, role), 201)
            .get("id").asString();
    }

    private String inviteBody(String subject, String role) {
        return "{\"email\":\"%s@example.org\",\"role\":\"%s\"}".formatted(subject, role);
    }

    private String createOrg(String token, String slug) throws Exception {
        return request("POST", ORGS, token, null, """
            {"name":"%s","slug":"%s"}
            """.formatted(slug, slug), 201).get("id").asString();
    }

    private String createBase(String token, String org) throws Exception {
        return request("POST", BASES, token, org, "{\"name\":\"Guides\"}", 201).get("id").asString();
    }

    private JsonNode request(String method, String path, String token, String org, String body, int expected)
            throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (token != null) request.header("Authorization", "Bearer " + token);
        if (org != null) request.header("X-Organization-Id", org);
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s: %s", method, path, response.body()).isEqualTo(expected);
        assertThat(response.headers().firstValue("X-Request-Id")).isPresent();
        return response.body().isBlank() ? null : json.readTree(response.body());
    }
}
