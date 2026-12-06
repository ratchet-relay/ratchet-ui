package com.ratchetrelay.ui.controller;

import static com.ratchetrelay.ui.RunningUi.expect;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.ANN;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.MARKER;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.clusterWithCertificate;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.fill;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.reason;
import static com.ratchetrelay.ui.controller.ClusterReadApiTest.unlock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ratchetrelay.client.exception.ChangePendingException;
import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.LeaderTransferFailedException;
import com.ratchetrelay.client.exception.RejectedException;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.ui.ClusterFixture;
import com.ratchetrelay.ui.FakeCluster;
import com.ratchetrelay.ui.FakeClusterSource;
import com.ratchetrelay.ui.RunningUi;
import com.ratchetrelay.ui.config.Database;
import com.ratchetrelay.ui.model.acl.AclRuleEntry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * The cluster API's writes through the whole app on SQLite, with a {@link FakeCluster} in place of
 * the SDK: every write path, the guards (versions at the backend's own read with no write called,
 * {@code confirm-reduction}, {@code ?confirm=}), the out-of-scope row of a topic admin's denial,
 * 202 for a wait that ran out, the audit rows of each outcome (none for dry runs and for refusals
 * before a call), and no message value in the log, the audit table or a problem.
 */
public class ClusterWriteApiTest {

    private static final String SECRET_VALUE = "VALUE-MARKER-7f3a: card 4111 for Ann";
    private static final String TXID = "0123456789abcdef01234567";

    @TempDir Path temp;

    @Test
    void topicWrites() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id + "/topics";

            JsonNode created =
                    expect(
                                    201,
                                    ui.post(
                                            path,
                                            "{\"name\":\"orders.us\",\"partitions\":2,"
                                                    + "\"retentionMs\":-1,\"encryption\":\"on\","
                                                    + "\"extensions\":[\"protobuf\"]}"))
                            .json();
            assertEquals("orders.us", created.get("name").asString());
            assertEquals(2, created.get("partitions").asInt());
            assertEquals(-1, created.get("retentionMs").asLong());
            assertTrue(created.get("encrypted").asBoolean());
            assertTrue(created.get("can").get("admin").asBoolean(), "admin on orders.*");
            Map<String, Object> row = lastAudit(ui, id);
            assertEquals("topic.create", row.get("action"));
            assertEquals("ok", row.get("outcome"));
            assertEquals("orders.us", row.get("target"));
            assertEquals(ANN, row.get("principal"));
            assertTrue(details(row).contains("\"topic-id\":\"100\""), details(row));
            assertTrue(details(row).contains("\"retention-ms\":\"-1\""), details(row));

            JsonNode exists = reason(409, "conflict", ui.post(path, "{\"name\":\"orders.us\"}"));
            assertEquals("TOPIC_EXISTS", exists.get("code").asString());
            row = lastAudit(ui, id);
            assertEquals("failed", row.get("outcome"));
            assertEquals("conflict", row.get("error"));
            assertTrue(details(row).contains("TOPIC_EXISTS"));

            int calls = fake.calls().size();
            int rows = auditCount(ui, id);
            reason(
                    400,
                    "invalid",
                    ui.post(path, "{\"name\":\"x\",\"group\":\"a\",\"createGroup\":\"b\"}"));
            reason(400, "invalid", ui.post(path, "{\"name\":\"x\",\"partitions\":0}"));
            reason(400, "invalid", ui.post(path, "{\"name\":\"x\",\"retentionMs\":0}"));
            reason(400, "invalid", ui.post(path, "{\"name\":\"x\",\"encryption\":\"maybe\"}"));
            reason(400, "invalid", ui.post(path, "{\"name\":\" \"}"));
            reason(400, "invalid", ui.post(path, "{\"name\":\"x\",\"extensions\":[\"a\",\"a\"]}"));
            assertEquals(calls, fake.calls().size(), "refused before any call");
            assertEquals(rows, auditCount(ui, id), "and not audited");

            // Alter: a dry run, the version checked at the backend's own read, the reduction guard.
            String shorter = "{\"settingsVersion\":3,\"retentionMs\":3600000}";
            fake.removedOnAlter(5);
            JsonNode dry = expect(200, ui.patch(path + "/orders.eu?dryRun=true", shorter)).json();
            assertTrue(dry.get("dryRun").asBoolean());
            assertEquals("RETENTION", dry.get("reductions").get(0).asString());
            assertEquals(3600000, dry.get("new").get("retentionMs").asLong());
            assertEquals(604800000, dry.get("old").get("retentionMs").asLong());
            assertEquals(5, dry.get("removedMessages").asLong());
            assertFalse(fake.calls().contains("alter"));
            assertEquals(rows, auditCount(ui, id), "a dry run is not audited");

            calls = fake.calls().size();
            JsonNode stale =
                    reason(
                            409,
                            "stale-version",
                            ui.patch(
                                    path + "/orders.eu",
                                    "{\"settingsVersion\":2,\"retentionMs\":3600000,"
                                            + "\"confirmReductions\":true}"));
            assertEquals(3, stale.get("version").asLong(), "the version the backend read");
            assertEquals(calls, fake.calls().size(), "no gateway write, not even a preview");

            JsonNode guard =
                    reason(409, "confirm-reduction", ui.patch(path + "/orders.eu", shorter));
            assertEquals("RETENTION", guard.get("impact").get("reductions").get(0).asString());
            assertEquals(5, guard.get("impact").get("removedMessages").asLong());
            assertFalse(fake.calls().contains("alter"), "nothing changed");
            assertEquals(rows, auditCount(ui, id), "the guard is not audited");

            JsonNode altered =
                    expect(
                                    200,
                                    ui.patch(
                                            path + "/orders.eu",
                                            "{\"settingsVersion\":3,\"retentionMs\":3600000,"
                                                    + "\"confirmReductions\":true}"))
                            .json();
            assertFalse(altered.get("dryRun").asBoolean());
            assertEquals(4, altered.get("settingsVersion").asLong());
            assertEquals(
                    4,
                    expect(200, ui.get(path + "/orders.eu"))
                            .json()
                            .get("settingsVersion")
                            .asLong());
            row = lastAudit(ui, id);
            assertEquals("topic.alter", row.get("action"));
            assertEquals("ok", row.get("outcome"));
            assertTrue(details(row).contains("\"confirmed-reductions\":\"true\""));
            assertTrue(details(row).contains("\"removed-messages\":\"5\""));
            assertTrue(details(row).contains("\"settings-version-after\":\"4\""));

            expect(
                    200,
                    ui.patch(
                            path + "/orders.eu",
                            "{\"settingsVersion\":4,\"maxMessageBytes\":2048}"));
            reason(400, "invalid", ui.patch(path + "/orders.eu", "{\"settingsVersion\":5}"));
            reason(400, "invalid", ui.patch(path + "/orders.eu", "{\"retentionMs\":5}"));
            reason(
                    400,
                    "invalid",
                    ui.patch(path + "/orders.eu", "{\"settingsVersion\":5,\"segmentBytes\":0}"));
            reason(
                    404,
                    "not-found",
                    ui.patch(path + "/none", "{\"settingsVersion\":1,\"segmentBytes\":10}"));

            // A refusal of the write itself: mapped, refreshed, audited denied.
            fake.fail("alter", new ServerException(ErrorCode.DENIED, 1, MARKER));
            JsonNode denied =
                    reason(
                            403,
                            "denied",
                            ui.patch(
                                    path + "/orders.eu",
                                    "{\"settingsVersion\":5,\"segmentBytes\":4096}"));
            assertTrue(denied.has("rightsChanged"));
            assertEquals("denied", lastAudit(ui, id).get("outcome"));

            // Extensions.
            String enable = "{\"extensionVersion\":0,\"enable\":[\"protobuf\"]}";
            JsonNode extDry =
                    expect(200, ui.put(path + "/orders.eu/extensions?dryRun=true", enable)).json();
            assertTrue(extDry.get("dryRun").asBoolean());
            assertEquals(1, extDry.get("added").asLong());
            assertFalse(fake.calls().contains("changeExtensions"));
            JsonNode ext = expect(200, ui.put(path + "/orders.eu/extensions", enable)).json();
            assertEquals(1, ext.get("extensionVersion").asLong());
            assertEquals(1, ext.get("enabledCount").asLong());
            assertEquals("topic.extensions", lastAudit(ui, id).get("action"));
            reason(409, "stale-version", ui.put(path + "/orders.eu/extensions", enable));
            reason(
                    400,
                    "invalid",
                    ui.put(
                            path + "/orders.eu/extensions",
                            "{\"extensionVersion\":1,\"enable\":[\"a\"],\"disable\":[\"a\"]}"));
            reason(
                    400,
                    "invalid",
                    ui.put(path + "/orders.eu/extensions", "{\"extensionVersion\":1}"));
            fake.fail("changeExtensions", new ServerException(ErrorCode.EXT_MISSING, 1, MARKER));
            JsonNode missing =
                    reason(
                            502,
                            "server-error",
                            ui.put(
                                    path + "/orders.eu/extensions",
                                    "{\"extensionVersion\":1,\"enable\":[\"json\"]}"));
            assertEquals("EXT_MISSING", missing.get("code").asString());

            // Drop: a dry run needs no confirm; a drop does.
            JsonNode dropDry = expect(200, ui.delete(path + "/misc?dryRun=true")).json();
            assertTrue(dropDry.get("dryRun").asBoolean());
            rows = auditCount(ui, id);
            reason(400, "invalid", ui.delete(path + "/misc"));
            reason(400, "invalid", ui.delete(path + "/misc?confirm=orders.eu"));
            assertFalse(fake.calls().contains("drop"));
            assertEquals(rows, auditCount(ui, id));
            JsonNode dropped = expect(200, ui.delete(path + "/misc?confirm=misc")).json();
            assertFalse(dropped.get("dryRun").asBoolean());
            assertEquals(404, ui.get(path + "/misc").status());
            row = lastAudit(ui, id);
            assertEquals("topic.drop", row.get("action"));
            assertTrue(details(row).contains("\"topic-id\":\"9\""));
            reason(404, "not-found", ui.delete(path + "/misc?confirm=misc"));
            assertEquals("failed", lastAudit(ui, id).get("outcome"));
        }
    }

    @Test
    void aclChanges() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id;
            expect(200, ui.get(path + "/me"));

            String bob = "spiffe://example.org/bob";
            JsonNode changed =
                    expect(
                                    200,
                                    ui.post(
                                            path + "/acls/changes",
                                            "{\"version\":5,\"grant\":[{\"principal\":\""
                                                    + bob
                                                    + "\",\"topic\":\"orders.eu.*\",\"actions\":"
                                                    + "[\"all\"]}],\"revoke\":[{\"principal\":\""
                                                    + bob
                                                    + "\",\"topic\":\"orders.eu\",\"actions\":"
                                                    + "[\"consume\"]}]}"))
                            .json();
            assertEquals(6, changed.get("version").asLong());
            AclRuleEntry granted = fake.aclTable().rules().get(3);
            assertEquals("orders.eu.*", granted.topic());
            assertEquals(
                    List.of("publish", "consume", "admin", "monitor"),
                    granted.actions(),
                    "all, spelled out in the server's order");
            assertEquals(4, fake.aclTable().rules().size(), "bob's orders.eu rule is gone");
            Map<String, Object> row = lastAudit(ui, id);
            assertEquals("acl.change", row.get("action"));
            assertEquals("acl", row.get("target"));
            assertTrue(details(row).contains("grant " + bob + " orders.eu.*"), details(row));
            assertTrue(details(row).contains("\"version-after\":\"6\""));
            int lists = fake.aclLists();
            expect(200, ui.get(path + "/me"));
            assertEquals(lists + 1, fake.aclLists(), "the rights cache was dropped");

            int calls = fake.calls().size();
            int rows = auditCount(ui, id);
            reason(
                    409,
                    "stale-version",
                    ui.post(
                            path + "/acls/changes",
                            "{\"version\":5,\"removePrincipals\":[\"" + bob + "\"]}"));
            reason(400, "invalid", ui.post(path + "/acls/changes", "{\"version\":6}"));
            reason(
                    400,
                    "invalid",
                    ui.post(path + "/acls/changes", "{\"removePrincipals\":[\"" + bob + "\"]}"));
            reason(400, "invalid", ui.post(path + "/acls/changes", grant(6, bob, "x", "fly")));
            reason(
                    400,
                    "invalid",
                    ui.post(path + "/acls/changes", grant(6, bob, "x*y", "consume")));
            reason(400, "invalid", ui.post(path + "/acls/changes", grant(6, "", "x", "consume")));
            StringJoiner many =
                    new StringJoiner(",", "{\"version\":6,\"removePrincipals\":[", "]}");

            for (int i = 0; i < 65; i++) {
                many.add("\"spiffe://example.org/p" + i + "\"");
            }

            reason(400, "invalid", ui.post(path + "/acls/changes", many.toString()));
            assertEquals(calls, fake.calls().size(), "refused before any change");
            assertEquals(rows, auditCount(ui, id));

            // A topic admin's denial names the first row out of scope.
            fake.fail("aclChange", new ServerException(ErrorCode.DENIED, 1, MARKER));
            JsonNode denied =
                    reason(
                            403,
                            "denied",
                            ui.post(
                                    path + "/acls/changes",
                                    "{\"version\":6,\"grant\":[{\"principal\":\""
                                            + bob
                                            + "\",\"topic\":\"orders.eu\",\"actions\":[\"consume\"]},"
                                            + "{\"principal\":\""
                                            + bob
                                            + "\",\"topic\":\"billing\",\"actions\":[\"consume\"]}]}"));
            assertEquals(1, denied.get("row").asInt());
            assertEquals("grant", denied.get("op").asString());
            assertEquals("billing", denied.get("topic").asString());
            assertEquals(bob, denied.get("principal").asString());
            assertFalse(denied.get("rightsChanged").asBoolean());
            assertEquals("denied", lastAudit(ui, id).get("outcome"));

            // A monitor grant by a topic admin: the server's BAD_REQUEST, explained.
            fake.fail("aclChange", new ServerException(ErrorCode.BAD_REQUEST, 1, MARKER));
            JsonNode monitor =
                    reason(
                            400,
                            "invalid",
                            ui.post(path + "/acls/changes", grant(6, bob, "orders.eu", "monitor")));
            assertTrue(monitor.get("detail").asString().contains("monitor counts only on *"));
            assertEquals("BAD_REQUEST", monitor.get("code").asString());
            assertEquals("failed", lastAudit(ui, id).get("outcome"));
        }
    }

    @Test
    void publishAndPreparedTransactions() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id + "/topics/orders.eu/messages";
            List<RunningUi.Reply> replies = new ArrayList<>();

            RunningUi.Reply first = ui.post(path, "{\"value\":\"" + SECRET_VALUE + "\"}");
            replies.add(first);
            JsonNode published = expect(201, first).json();
            assertEquals("PUBLISHED", published.get("result").asString());
            String messageId = published.get("messageId").asString();
            assertEquals(SECRET_VALUE, fake.lastPublishedValue());
            RunningUi.Reply again =
                    ui.post(
                            path,
                            "{\"id\":\"" + messageId + "\",\"value\":\"" + SECRET_VALUE + "\"}");
            replies.add(again);
            assertEquals("PUBLISHED", expect(201, again).json().get("result").asString());
            assertEquals(List.of(messageId), fake.published("orders.eu"), "stored once");
            Map<String, Object> row = lastAudit(ui, id);
            assertEquals("message.publish", row.get("action"));
            assertTrue(details(row).contains("\"result\":\"PUBLISHED\""));
            assertTrue(details(row).contains("\"message-id\":\"" + messageId + "\""));
            assertTrue(
                    details(row)
                            .contains(
                                    "\"value-bytes\":\""
                                            + SECRET_VALUE.getBytes(StandardCharsets.UTF_8).length
                                            + "\""));

            String base64 =
                    Base64.getEncoder()
                            .encodeToString(SECRET_VALUE.getBytes(StandardCharsets.UTF_8));
            RunningUi.Reply encoded =
                    ui.post(path, "{\"value\":\"" + base64 + "\",\"encoding\":\"base64\"}");
            replies.add(encoded);
            expect(201, encoded);
            assertEquals(SECRET_VALUE, fake.lastPublishedValue(), "decoded before sending");

            int calls = fake.calls().size();
            int rows = auditCount(ui, id);
            replies.add(
                    reasonReply(
                            400,
                            ui.post(
                                    path,
                                    "{\"value\":\""
                                            + SECRET_VALUE
                                            + "!\",\"encoding\":\"base64\"}")));
            replies.add(
                    reasonReply(
                            400,
                            ui.post(path, "{\"id\":\"nope\",\"value\":\"" + SECRET_VALUE + "\"}")));
            replies.add(
                    reasonReply(
                            400,
                            ui.post(
                                    path,
                                    "{\"id\":\"00000000-0000-0000-0000-000000000000\",\"value\":\"v\"}")));
            replies.add(
                    reasonReply(
                            400,
                            ui.post(
                                    path,
                                    "{\"value\":\"" + SECRET_VALUE + "\",\"encoding\":\"hex\"}")));
            replies.add(reasonReply(400, ui.post(path, "{\"id\":\"x\"}")));
            replies.add(reasonReply(400, ui.post(path, "{\"value\":\"" + SECRET_VALUE + "\"")));
            replies.add(reasonReply(400, ui.post(path, "\"" + "a".repeat(1_500_000) + "\"")));
            fake.maxMessageBytes(10);
            RunningUi.Reply large = ui.post(path, "{\"value\":\"" + SECRET_VALUE + "\"}");
            replies.add(large);
            assertEquals(10, reason(400, "invalid", large).get("maxMessageBytes").asLong());
            assertEquals(calls, fake.calls().size(), "refused before any publish");
            assertEquals(rows, auditCount(ui, id));
            fake.maxMessageBytes(1024);

            fake.fail("publish", new RejectedException("schema", 7, "no such field", MARKER));
            RunningUi.Reply rejected = ui.post(path, "{\"value\":\"" + SECRET_VALUE + "\"}");
            replies.add(rejected);
            JsonNode problem = reason(422, "rejected", rejected);
            assertEquals("schema", problem.get("extension").asString());
            row = lastAudit(ui, id);
            assertEquals("failed", row.get("outcome"));
            assertEquals("rejected", row.get("error"));
            assertTrue(details(row).contains("\"extension\":\"schema\""));
            assertTrue(details(row).contains("\"extension-code\":\"7\""));
            assertTrue(details(row).contains("\"extension-text\":\"no such field\""));

            // The value is nowhere but in what reached the gateway.
            for (RunningUi.Reply r : replies) {
                assertFalse(r.body().contains("VALUE-MARKER-7f3a"), r.body());
            }

            assertFalse(ui.logText().contains("VALUE-MARKER-7f3a"), "never logged");
            assertFalse(ui.logText().contains(base64), "nor in base64");
            assertFalse(allAudit(ui).contains("VALUE-MARKER-7f3a"), "never audited");
            assertFalse(allAudit(ui).contains(base64));

            // Prepared transactions.
            String tx = "/api/clusters/" + id + "/transactions/";
            assertEquals(204, ui.post(tx + TXID + "/commit", "").status());
            assertEquals(204, ui.post(tx + TXID + "/rollback", "").status());
            assertEquals(List.of("commit " + TXID, "rollback " + TXID), fake.decided());
            row = lastAudit(ui, id);
            assertEquals("transaction.rollback", row.get("action"));
            assertEquals(TXID, row.get("target"));
            reason(400, "invalid", ui.post(tx + "0123456789ABCDEF01234567/commit", ""));
            reason(400, "invalid", ui.post(tx + "0123/commit", ""));
            fake.fail("commitPrepared", new ServerException(ErrorCode.TXN_UNKNOWN, 1, MARKER));
            reason(404, "not-found", ui.post(tx + TXID + "/commit", ""));
            fake.fail("rollbackPrepared", new ServerException(ErrorCode.TXN_COMMITTED, 1, MARKER));
            reason(409, "conflict", ui.post(tx + TXID + "/rollback", ""));
            assertEquals("failed", lastAudit(ui, id).get("outcome"));
        }
    }

    @Test
    void membershipLeaderTransferAndSettings() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            FakeCluster fake = fill(ui);
            String path = "/api/clusters/" + id;

            JsonNode added =
                    expect(201, ui.post(path + "/nodes", "{\"address\":\"n3.example:7443\"}"))
                            .json();
            assertEquals(3, added.get("id").asInt());
            assertFalse(added.get("seed").asBoolean(), "not in the cluster entry's node list");
            Map<String, Object> row = lastAudit(ui, id);
            assertEquals("node.add", row.get("action"));
            assertEquals("n3.example:7443", row.get("target"));
            assertTrue(details(row).contains("\"wait-for\":\"MEMBER\""));
            assertTrue(details(row).contains("\"node-id\":\"3\""));

            int calls = fake.calls().size();
            reason(400, "invalid", ui.post(path + "/nodes", "{\"address\":\"n4.example\"}"));
            reason(400, "invalid", ui.post(path + "/nodes", "{\"address\":\"n4:99999\"}"));
            reason(
                    400,
                    "invalid",
                    ui.post(path + "/nodes", "{\"address\":\"n4:1\",\"waitFor\":\"never\"}"));
            reason(
                    400,
                    "invalid",
                    ui.post(
                            path + "/nodes",
                            "{\"address\":\"n4:1\",\"readOnly\":true,\"waitFor\":\"VOTER\"}"));
            assertEquals(calls, fake.calls().size());
            expect(
                    201,
                    ui.post(path + "/nodes", "{\"address\":\"[::1]:7443\",\"waitFor\":\"voter\"}"));

            fake.fail("add", new ChangePendingException(MARKER));
            RunningUi.Reply pending = ui.post(path + "/nodes", "{\"address\":\"n5.example:7443\"}");
            assertEquals(202, pending.status());
            assertFalse(pending.json().get("done").asBoolean());
            assertEquals("pending", lastAudit(ui, id).get("outcome"));

            JsonNode promoted = expect(200, ui.post(path + "/nodes/3/promote", "")).json();
            assertTrue(promoted.get("voting").asBoolean());
            assertEquals("node.promote", lastAudit(ui, id).get("action"));
            calls = fake.calls().size();
            reason(404, "not-found", ui.post(path + "/nodes/9/promote", ""));
            reason(404, "not-found", ui.delete(path + "/nodes/9"));
            assertEquals(calls, fake.calls().size(), "no node 9: nothing sent");

            fake.fail("remove", new ServerException(ErrorCode.MEMBER_IS_LEADER, 1, MARKER));
            RunningUi.Reply leads = ui.delete(path + "/nodes/1");
            JsonNode leader = reason(503, "retry", leads);
            assertTrue(leader.get("detail").asString().contains("transfer"));
            assertEquals("1", leads.retryAfter());
            JsonNode removed = expect(200, ui.delete(path + "/nodes/1")).json();
            assertTrue(removed.get("done").asBoolean());
            assertTrue(removed.get("seed").asBoolean(), "the cluster entry still dials it");
            assertFalse(expect(200, ui.delete(path + "/nodes/3")).json().get("seed").asBoolean());
            row = lastAudit(ui, id);
            assertEquals("node.remove", row.get("action"));
            assertEquals("ok", row.get("outcome"));

            // Leader transfer.
            assertEquals(
                    2,
                    expect(200, ui.post(path + "/groups/default/leader", "{\"to\":2}"))
                            .json()
                            .get("leader")
                            .asInt());
            row = lastAudit(ui, id);
            assertEquals("group.transfer-leader", row.get("action"));
            assertTrue(details(row).contains("\"to\":\"2\""));
            expect(200, ui.post(path + "/groups/default/leader", "{}"));
            reason(404, "not-found", ui.post(path + "/groups/default/leader", "{\"to\":9}"));
            fake.fail("transferLeader", new LeaderTransferFailedException(MARKER, "default", null));
            JsonNode lost = reason(503, "retry", ui.post(path + "/groups/default/leader", "{}"));
            assertEquals("default", lost.get("group").asString());
            assertTrue(lost.get("leader").isNull());
            fake.fail("transferLeader", new ChangePendingException(MARKER));
            assertEquals(202, ui.post(path + "/groups/default/leader", "{}").status());

            // Settings.
            JsonNode set =
                    expect(200, ui.put(path + "/settings/min-voters", "{\"value\":2}")).json();
            assertFalse(set.get("restartRequired").asBoolean());
            assertEquals(2, fake.settingsNow().minVoters());
            row = lastAudit(ui, id);
            assertEquals("cluster-setting.set", row.get("action"));
            assertEquals("min-voters", row.get("target"));
            assertTrue(details(row).contains("\"old\":\"3\""), details(row));
            assertTrue(details(row).contains("\"new\":\"2\""));
            assertTrue(
                    expect(200, ui.put(path + "/settings/max-frame-bytes", "{\"value\":2097152}"))
                            .json()
                            .get("restartRequired")
                            .asBoolean());
            calls = fake.calls().size();
            reason(404, "not-found", ui.put(path + "/settings/colour", "{\"value\":2}"));
            reason(400, "invalid", ui.put(path + "/settings/min-voters", "{\"value\":0}"));
            reason(400, "invalid", ui.put(path + "/settings/min-voters", "{}"));
            assertEquals(calls, fake.calls().size());
            fake.fail("setSetting", new ChangePendingException(MARKER));
            RunningUi.Reply waiting = ui.put(path + "/settings/max-groups", "{\"value\":8}");
            assertEquals(202, waiting.status());
            assertEquals("{\"done\":false}", waiting.body());
            assertEquals("pending", lastAudit(ui, id).get("outcome"));
        }
    }

    @Test
    void refusalsBeforeAnyCallAreNotAudited() {
        try (RunningUi ui = start()) {
            long root = ClusterFixture.setUp(ui);
            long id = clusterWithCertificate(ui, root, "prod", Instant.now().plusSeconds(3600));
            long none = clusterWithCertificate(ui, root, "bare", null);
            long expired = clusterWithCertificate(ui, root, "old", Instant.now().minusSeconds(60));
            FakeCluster fake = fill(ui);
            String body = "{\"name\":\"t\"}";

            assertEquals(
                    401,
                    ui.freshClient().post("/api/clusters/" + id + "/topics", body).status(),
                    "signed out");
            reason(409, "no-certificate", ui.post("/api/clusters/" + none + "/topics", body));
            reason(
                    409,
                    "certificate-expired",
                    ui.post("/api/clusters/" + expired + "/topics", body));
            expect(204, ui.post("/api/session/lock", ""));
            reason(423, "locked", ui.post("/api/clusters/" + id + "/topics", body));
            unlock(ui);
            assertTrue(fake.calls().isEmpty());
            assertEquals(0, auditCount(ui, id) + auditCount(ui, none) + auditCount(ui, expired));
        }
    }

    private RunningUi start() {
        return RunningUi.start(temp.resolve("data"), Map.of(), FakeClusterSource.class);
    }

    private static String grant(long version, String principal, String topic, String action) {
        return "{\"version\":"
                + version
                + ",\"grant\":[{\"principal\":\""
                + principal
                + "\",\"topic\":\""
                + topic
                + "\",\"actions\":[\""
                + action
                + "\"]}]}";
    }

    private static RunningUi.Reply reasonReply(int status, RunningUi.Reply reply) {
        reason(status, "invalid", reply);
        return reply;
    }

    private static int auditCount(RunningUi ui, long clusterId) {
        return ClusterReadApiTest.auditRows(ui, clusterId);
    }

    private static Map<String, Object> lastAudit(RunningUi ui, long clusterId) {
        return ui.bean(Database.class)
                .jdbc()
                .sql(
                        "SELECT action, target, outcome, error, details, principal FROM audit_event"
                                + " WHERE cluster_id = :c ORDER BY id DESC LIMIT 1")
                .param("c", clusterId)
                .query()
                .singleRow();
    }

    private static String details(Map<String, Object> row) {
        Object d = row.get("details");
        return d == null ? "" : d.toString();
    }

    private static String allAudit(RunningUi ui) {
        StringBuilder out = new StringBuilder();

        for (Map<String, Object> r :
                ui.bean(Database.class)
                        .jdbc()
                        .sql("SELECT * FROM audit_event")
                        .query()
                        .listOfRows()) {
            out.append(r).append('\n');
        }

        return out.toString();
    }
}
