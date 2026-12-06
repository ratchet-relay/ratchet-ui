package com.ratchetrelay.ui;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.exception.ErrorCode;
import com.ratchetrelay.client.exception.ServerException;
import com.ratchetrelay.client.exception.StaleVersionException;
import com.ratchetrelay.ui.cluster.Cluster;
import com.ratchetrelay.ui.connect.ClientFactory;
import com.ratchetrelay.ui.connect.ClientKey;
import com.ratchetrelay.ui.message.MessageGateway;
import com.ratchetrelay.ui.message.PublishedView;
import com.ratchetrelay.ui.node.ClusterHealthView;
import com.ratchetrelay.ui.node.ClusterSetting;
import com.ratchetrelay.ui.node.ClusterSettingsView;
import com.ratchetrelay.ui.node.GroupView;
import com.ratchetrelay.ui.node.NodeGateway;
import com.ratchetrelay.ui.node.NodeHealthView;
import com.ratchetrelay.ui.node.NodeView;
import com.ratchetrelay.ui.rights.AclEdit;
import com.ratchetrelay.ui.rights.AclGateway;
import com.ratchetrelay.ui.rights.AclTableView;
import com.ratchetrelay.ui.rights.RuleView;
import com.ratchetrelay.ui.topic.AlterImpactView;
import com.ratchetrelay.ui.topic.DropImpactView;
import com.ratchetrelay.ui.topic.ExtensionEdit;
import com.ratchetrelay.ui.topic.ExtensionImpactView;
import com.ratchetrelay.ui.topic.SampleView;
import com.ratchetrelay.ui.topic.TopicEdit;
import com.ratchetrelay.ui.topic.TopicGateway;
import com.ratchetrelay.ui.topic.TopicSpec;
import com.ratchetrelay.ui.topic.TopicView;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A cluster in memory for whole-app tests, in place of the SDK: the client factory gives a stub
 * client that connects nowhere, and the gateways answer from what the test set. {@link #fail} makes
 * the next call of one operation throw (the SDK's real exceptions have public constructors), so the
 * problem mapping runs end to end. Operations: {@code acls}, {@code nodes}, {@code health}, {@code
 * nodeHealth}, {@code groups}, {@code settings}, {@code topics}, {@code topic}, {@code sample}; the
 * writes {@code create}, {@code previewAlter}, {@code alter}, {@code previewDrop}, {@code drop},
 * {@code previewExtensions}, {@code changeExtensions}, {@code aclChange}, {@code add}, {@code
 * promote}, {@code remove}, {@code transferLeader}, {@code setSetting}, {@code maxMessageBytes},
 * {@code publish}, {@code commitPrepared}, {@code rollbackPrepared}. The writes change what the
 * fake holds, as the server would, and recheck versions as the SDK gateways do; {@link #calls()}
 * lists every write method called (dry runs included), so a test can tell that none was.
 */
public final class FakeCluster
        implements ClientFactory, AclGateway, NodeGateway, TopicGateway, MessageGateway {

    private final Map<String, Deque<RuntimeException>> failures = new HashMap<>();
    private final AtomicInteger aclLists = new AtomicInteger();
    private final AtomicInteger connects = new AtomicInteger();
    private AclTableView acls = new AclTableView(1, List.of());
    private List<NodeView> nodes = List.of();
    private Map<String, NodeHealthView> nodeHealth = Map.of();
    private List<GroupView> groups = List.of();
    private ClusterSettingsView settings = new ClusterSettingsView(1, 1, 1, 1);
    private final Map<String, TopicView> topics = new LinkedHashMap<>();
    private final Map<String, SampleView> samples = new HashMap<>();
    private int lastBudget;
    private final List<String> calls = new ArrayList<>();
    private final Map<String, List<String>> published = new HashMap<>();
    private final List<String> decided = new ArrayList<>();
    private long maxMessageBytes = 1024;
    private long removedOnAlter;
    private long nextTopicId = 100;
    private String lastPublishedValue;

    /**
     * Makes the next call of an operation throw.
     *
     * @param operation the operation
     * @param e what it throws
     */
    public synchronized void fail(String operation, RuntimeException e) {
        failures.computeIfAbsent(operation, k -> new ArrayDeque<>()).add(e);
    }

    /**
     * @param version the table's version
     * @param rules the rules every caller sees
     */
    public synchronized void acls(long version, List<RuleView> rules) {
        this.acls = new AclTableView(version, rules);
    }

    /**
     * @param value the nodes
     * @param health each node's own health, by address
     */
    public synchronized void nodes(List<NodeView> value, Map<String, NodeHealthView> health) {
        this.nodes = List.copyOf(value);
        this.nodeHealth = Map.copyOf(health);
    }

    /**
     * @param value the groups
     */
    public synchronized void groups(List<GroupView> value) {
        this.groups = List.copyOf(value);
    }

    /**
     * @param value the settings
     */
    public synchronized void settings(ClusterSettingsView value) {
        this.settings = value;
    }

    /**
     * @param value a topic, and the message a sample gives (or null)
     * @param sample the sample
     */
    public synchronized void topic(TopicView value, SampleView sample) {
        topics.put(value.name(), value);

        if (sample != null) {
            samples.put(value.name(), sample);
        }
    }

    /**
     * @return how many ACL lists were read
     */
    public int aclLists() {
        return aclLists.get();
    }

    /**
     * @return how many clients were built
     */
    public int connects() {
        return connects.get();
    }

    /**
     * @return the budget of the last sample
     */
    public synchronized int lastBudget() {
        return lastBudget;
    }

    @Override
    public RatchetClient connect(Cluster cluster, ClientKey key) {
        connects.incrementAndGet();
        return (RatchetClient)
                Proxy.newProxyInstance(
                        RatchetClient.class.getClassLoader(),
                        new Class<?>[] {RatchetClient.class},
                        (proxy, method, args) ->
                                switch (method.getName()) {
                                    case "close" -> null;
                                    case "toString" -> "FakeCluster client";
                                    case "hashCode" -> System.identityHashCode(proxy);
                                    case "equals" -> proxy == args[0];
                                    default ->
                                            throw new UnsupportedOperationException(
                                                    "the fake client does not " + method.getName());
                                });
    }

    @Override
    public synchronized AclTableView list(RatchetClient client) {
        aclLists.incrementAndGet();
        maybeFail("acls");
        return acls;
    }

    @Override
    public synchronized AclTableView list(RatchetClient client, String principal) {
        aclLists.incrementAndGet();
        maybeFail("acls");
        List<RuleView> rules = new ArrayList<>();

        for (RuleView r : acls.rules()) {
            if (r.principal().equals(principal)) {
                rules.add(r);
            }
        }

        return new AclTableView(acls.version(), rules);
    }

    @Override
    public synchronized List<NodeView> nodes(RatchetClient client) {
        maybeFail("nodes");
        return nodes;
    }

    @Override
    public synchronized ClusterHealthView health(RatchetClient client) {
        maybeFail("health");
        String worst = "OK";

        for (NodeView n : nodes) {
            if (!n.health().state().equals("OK")) {
                worst = n.health().state();
            }
        }

        return new ClusterHealthView(worst, nodes);
    }

    @Override
    public synchronized NodeHealthView nodeHealth(RatchetClient client, String address) {
        maybeFail("nodeHealth");
        return nodeHealth.get(address);
    }

    @Override
    public synchronized List<GroupView> groups(RatchetClient client) {
        maybeFail("groups");
        return groups;
    }

    @Override
    public synchronized ClusterSettingsView settings(RatchetClient client) {
        maybeFail("settings");
        return settings;
    }

    @Override
    public synchronized List<TopicView> topics(RatchetClient client, String pattern) {
        maybeFail("topics");
        List<TopicView> out = new ArrayList<>();

        for (TopicView t : topics.values()) {
            if (pattern == null
                    || (pattern.endsWith("*")
                            ? t.name().startsWith(pattern.substring(0, pattern.length() - 1))
                            : t.name().equals(pattern))) {
                out.add(t);
            }
        }

        return out;
    }

    @Override
    public synchronized Optional<TopicView> topic(RatchetClient client, String name) {
        maybeFail("topic");
        return Optional.ofNullable(topics.get(name));
    }

    @Override
    public synchronized Optional<SampleView> sample(
            RatchetClient client, String name, int budgetBytes) {
        maybeFail("sample");
        lastBudget = budgetBytes;
        return Optional.ofNullable(samples.get(name));
    }

    /**
     * @return the write methods called so far, in order (dry runs included)
     */
    public synchronized List<String> calls() {
        return List.copyOf(calls);
    }

    /**
     * @param bytes the largest message the fake server takes
     */
    public synchronized void maxMessageBytes(long bytes) {
        this.maxMessageBytes = bytes;
    }

    /**
     * @param messages what a reducing alter says it deletes
     */
    public synchronized void removedOnAlter(long messages) {
        this.removedOnAlter = messages;
    }

    /**
     * @return the transactions decided: {@code commit <id>} or {@code rollback <id>}
     */
    public synchronized List<String> decided() {
        return List.copyOf(decided);
    }

    /**
     * @param topic a topic
     * @return the ids of the messages published to it
     */
    public synchronized List<String> published(String topic) {
        return List.copyOf(published.getOrDefault(topic, List.of()));
    }

    /**
     * @return the last value published, as UTF-8 text (to check what reached the gateway)
     */
    public synchronized String lastPublishedValue() {
        return lastPublishedValue;
    }

    /**
     * @param name a topic
     * @return the topic as the fake holds it
     */
    public synchronized Optional<TopicView> topicNamed(String name) {
        return Optional.ofNullable(topics.get(name));
    }

    /**
     * @return the ACL table as the fake holds it
     */
    public synchronized AclTableView aclTable() {
        return acls;
    }

    /**
     * @return the nodes as the fake holds them
     */
    public synchronized List<NodeView> nodeList() {
        return nodes;
    }

    /**
     * @return the settings as the fake holds them
     */
    public synchronized ClusterSettingsView settingsNow() {
        return settings;
    }

    @Override
    public synchronized TopicView create(RatchetClient client, TopicSpec spec) {
        write("create");

        if (topics.containsKey(spec.name())) {
            throw new ServerException(ErrorCode.TOPIC_EXISTS, 1, "topic exists: " + spec.name());
        }

        TopicView.Builder b =
                TopicView.builder(spec.name(), nextTopicId++, spec.group().orElse("default"))
                        .partitions(spec.partitions().orElse(1))
                        .maxMessageBytes(spec.maxMessageBytes().orElse(1048576L))
                        .segmentBytes(spec.segmentBytes().orElse(67108864L))
                        .encrypted(spec.encryption() == TopicSpec.Encryption.ON)
                        .settingsVersion(1)
                        .extensionVersion(1)
                        .extensions(spec.extensions());

        if (spec.retainForever()) {
            b.retainForever();
        } else {
            spec.retention().ifPresent(b::retention);
        }

        TopicView t = b.build();
        topics.put(t.name(), t);
        return t;
    }

    @Override
    public synchronized AlterImpactView previewAlter(RatchetClient client, TopicEdit edit) {
        write("previewAlter");
        return impact(current(edit.name(), edit.settingsVersion(), true), edit);
    }

    @Override
    public synchronized AlterImpactView alter(RatchetClient client, TopicEdit edit) {
        write("alter");
        TopicView t = current(edit.name(), edit.settingsVersion(), true);
        AlterImpactView impact = impact(t, edit);
        TopicView.Builder b =
                copy(t).settingsVersion(impact.settingsVersion())
                        .maxMessageBytes(impact.newMaxMessageBytes())
                        .segmentBytes(impact.newSegmentBytes())
                        .messageCount(t.messageCount() - impact.removedMessages());

        if (edit.retainForever()) {
            b.retainForever();
        } else {
            edit.retention().ifPresent(b::retention);
        }

        topics.put(t.name(), b.build());
        return impact;
    }

    @Override
    public synchronized DropImpactView previewDrop(RatchetClient client, String name) {
        write("previewDrop");
        return dropImpact(existing(name));
    }

    @Override
    public synchronized DropImpactView drop(RatchetClient client, String name) {
        write("drop");
        DropImpactView d = dropImpact(existing(name));
        topics.remove(name);
        samples.remove(name);
        return d;
    }

    @Override
    public synchronized ExtensionImpactView previewExtensions(
            RatchetClient client, ExtensionEdit edit) {
        write("previewExtensions");
        return extensionImpact(current(edit.name(), edit.extensionVersion(), false), edit);
    }

    @Override
    public synchronized ExtensionImpactView changeExtensions(
            RatchetClient client, ExtensionEdit edit) {
        write("changeExtensions");
        TopicView t = current(edit.name(), edit.extensionVersion(), false);
        ExtensionImpactView impact = extensionImpact(t, edit);
        List<String> now = new ArrayList<>(t.extensions());
        now.removeAll(edit.disable());

        for (String e : edit.enable()) {
            if (!now.contains(e)) {
                now.add(e);
            }
        }

        topics.put(
                t.name(),
                copy(t).extensionVersion(impact.extensionVersion()).extensions(now).build());
        return impact;
    }

    @Override
    public synchronized long change(RatchetClient client, AclEdit edit) {
        write("aclChange");

        if (edit.version() != acls.version()) {
            throw new StaleVersionException("ACL table version " + acls.version());
        }

        List<RuleView> rules = new ArrayList<>(acls.rules());

        for (AclEdit.Row row : edit.rows()) {
            switch (row.op()) {
                case GRANT -> rules = grant(rules, row);
                case REVOKE -> rules = revoke(rules, row);
                case REMOVE_PRINCIPAL -> rules.removeIf(r -> r.principal().equals(row.principal()));
            }
        }

        acls = new AclTableView(acls.version() + 1, rules);
        return acls.version();
    }

    @Override
    public synchronized NodeView add(
            RatchetClient client,
            String address,
            boolean readOnly,
            boolean waitForVoter,
            Duration wait) {
        write("add");
        int id = 1;

        for (NodeView n : nodes) {
            id = Math.max(id, n.id() + 1);
        }

        NodeView added =
                NodeView.builder(id, address)
                        .readOnly(readOnly)
                        .voting(waitForVoter)
                        .health(new NodeHealthView("OK", List.of(), 0))
                        .build();
        List<NodeView> next = new ArrayList<>(nodes);
        next.add(added);
        nodes = List.copyOf(next);
        return added;
    }

    @Override
    public synchronized NodeView promote(RatchetClient client, String address, Duration wait) {
        write("promote");
        List<NodeView> next = new ArrayList<>();
        NodeView promoted = null;

        for (NodeView n : nodes) {
            if (n.address().equals(address)) {
                promoted =
                        NodeView.builder(n.id(), n.address())
                                .voting(true)
                                .answering(n.answering())
                                .health(n.health())
                                .build();
                next.add(promoted);
            } else {
                next.add(n);
            }
        }

        nodes = List.copyOf(next);
        return promoted;
    }

    @Override
    public synchronized void remove(RatchetClient client, String address, Duration wait) {
        write("remove");
        List<NodeView> next = new ArrayList<>(nodes);
        next.removeIf(n -> n.address().equals(address));
        nodes = List.copyOf(next);
    }

    @Override
    public synchronized NodeView transferLeader(
            RatchetClient client, String group, String to, Duration wait) {
        write("transferLeader");

        for (NodeView n : nodes) {
            if (to == null ? n.voting() && !n.answering() : n.address().equals(to)) {
                return n;
            }
        }

        return nodes.get(0);
    }

    @Override
    public void checkSetting(ClusterSetting setting, long value) {
        if (value < 1 || value > 1_000_000_000L) {
            throw new IllegalArgumentException(setting.id() + " out of range: " + value);
        }
    }

    @Override
    public synchronized boolean setSetting(
            RatchetClient client, ClusterSetting setting, long value, Duration wait) {
        write("setSetting");
        settings =
                new ClusterSettingsView(
                        setting == ClusterSetting.MAX_FRAME_BYTES
                                ? value
                                : settings.maxFrameBytes(),
                        setting == ClusterSetting.MAX_INFLIGHT_APPENDS
                                ? (int) value
                                : settings.maxInflightAppends(),
                        setting == ClusterSetting.MIN_VOTERS ? (int) value : settings.minVoters(),
                        setting == ClusterSetting.MAX_GROUPS ? (int) value : settings.maxGroups());
        return setting == ClusterSetting.MAX_FRAME_BYTES;
    }

    @Override
    public synchronized long maxMessageBytes(RatchetClient client) {
        maybeFail("maxMessageBytes");
        return maxMessageBytes;
    }

    @Override
    public synchronized PublishedView publish(
            RatchetClient client, String topic, UUID id, byte[] value) {
        write("publish");
        lastPublishedValue = new String(value, StandardCharsets.UTF_8);
        List<String> ids = published.computeIfAbsent(topic, k -> new ArrayList<>());

        // As the server: a transaction of one message holds no duplicate; an id committed before
        // is dropped at the commit, and the publish still said PUBLISHED.
        if (!ids.contains(id.toString())) {
            ids.add(id.toString());
        }

        return new PublishedView(id.toString(), "PUBLISHED");
    }

    @Override
    public synchronized void commitPrepared(RatchetClient client, String transactionId) {
        write("commitPrepared");
        decided.add("commit " + transactionId);
    }

    @Override
    public synchronized void rollbackPrepared(RatchetClient client, String transactionId) {
        write("rollbackPrepared");
        decided.add("rollback " + transactionId);
    }

    private void write(String operation) {
        calls.add(operation);
        maybeFail(operation);
    }

    private TopicView existing(String name) {
        TopicView t = topics.get(name);

        if (t == null) {
            throw new ServerException(ErrorCode.UNKNOWN_TOPIC, 1, "no topic " + name);
        }

        return t;
    }

    /** The topic, its settings (or extensions) version checked as the SDK gateway checks it. */
    private TopicView current(String name, long version, boolean settings) {
        TopicView t = existing(name);
        long now = settings ? t.settingsVersion() : t.extensionVersion();

        if (now != version) {
            throw new StaleVersionException("version " + now + ", not " + version);
        }

        return t;
    }

    private AlterImpactView impact(TopicView t, TopicEdit edit) {
        List<String> changed = new ArrayList<>();
        List<String> reductions = new ArrayList<>();
        Long oldMs = t.retainForever() ? -1L : t.retention().map(Duration::toMillis).orElse(null);
        Long newMs = oldMs;

        if (edit.retainForever() || edit.retention().isPresent()) {
            newMs = edit.retainForever() ? -1L : edit.retention().get().toMillis();
            changed.add("RETENTION");

            if (newMs != -1 && (oldMs == null || oldMs == -1 || newMs < oldMs)) {
                reductions.add("RETENTION");
            }
        }

        long newMax = edit.maxMessageBytes().orElse(t.maxMessageBytes());

        if (edit.maxMessageBytes().isPresent()) {
            changed.add("MAX_MESSAGE_BYTES");

            if (newMax < t.maxMessageBytes()) {
                reductions.add("MAX_MESSAGE_BYTES");
            }
        }

        long newSegment = edit.segmentBytes().orElse(t.segmentBytes());

        if (edit.segmentBytes().isPresent()) {
            changed.add("SEGMENT_BYTES");
        }

        long removed = reductions.contains("RETENTION") ? removedOnAlter : 0;
        return AlterImpactView.builder(t.id(), t.settingsVersion() + 1)
                .changed(changed)
                .reductions(reductions)
                .retentionMs(oldMs, newMs)
                .maxMessageBytes(t.maxMessageBytes(), newMax)
                .segmentBytes(t.segmentBytes(), newSegment)
                .removed(removed == 0 ? 0 : 1, removed * 10, removed)
                .build();
    }

    private static DropImpactView dropImpact(TopicView t) {
        return DropImpactView.builder(t.id())
                .partitions(t.partitions())
                .messageCount(t.messageCount())
                .bytes(t.messageCount() * 10)
                .build();
    }

    private static ExtensionImpactView extensionImpact(TopicView t, ExtensionEdit edit) {
        long added = 0;

        for (String e : edit.enable()) {
            if (!t.extensions().contains(e)) {
                added++;
            }
        }

        long removed = 0;

        for (String e : edit.disable()) {
            if (t.extensions().contains(e)) {
                removed++;
            }
        }

        return new ExtensionImpactView(
                t.id(),
                t.extensionVersion() + 1,
                added,
                removed,
                t.extensions().size() + added - removed);
    }

    private static TopicView.Builder copy(TopicView t) {
        TopicView.Builder b =
                TopicView.builder(t.name(), t.id(), t.group())
                        .partitions(t.partitions())
                        .maxMessageBytes(t.maxMessageBytes())
                        .segmentBytes(t.segmentBytes())
                        .messageCount(t.messageCount())
                        .encrypted(t.encrypted())
                        .settingsVersion(t.settingsVersion())
                        .extensionVersion(t.extensionVersion())
                        .extensions(t.extensions());

        if (t.retainForever()) {
            b.retainForever();
        } else {
            t.retention().ifPresent(b::retention);
        }

        return b;
    }

    private static List<RuleView> grant(List<RuleView> rules, AclEdit.Row row) {
        List<RuleView> out = new ArrayList<>();
        boolean found = false;

        for (RuleView r : rules) {
            if (r.principal().equals(row.principal()) && r.topic().equals(row.topic())) {
                List<String> actions = new ArrayList<>(r.actions());

                for (String a : row.actions()) {
                    if (!actions.contains(a)) {
                        actions.add(a);
                    }
                }

                out.add(new RuleView(r.principal(), r.topic(), actions));
                found = true;
            } else {
                out.add(r);
            }
        }

        if (!found) {
            out.add(new RuleView(row.principal(), row.topic(), row.actions()));
        }

        return out;
    }

    private static List<RuleView> revoke(List<RuleView> rules, AclEdit.Row row) {
        List<RuleView> out = new ArrayList<>();

        for (RuleView r : rules) {
            if (r.principal().equals(row.principal()) && r.topic().equals(row.topic())) {
                List<String> actions = new ArrayList<>(r.actions());
                actions.removeAll(row.actions());

                if (!actions.isEmpty()) {
                    out.add(new RuleView(r.principal(), r.topic(), actions));
                }
            } else {
                out.add(r);
            }
        }

        return out;
    }

    private void maybeFail(String operation) {
        Deque<RuntimeException> queue = failures.get(operation);

        if (queue != null && !queue.isEmpty()) {
            throw queue.poll();
        }
    }
}
