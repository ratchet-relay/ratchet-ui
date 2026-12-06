package com.ratchetrelay.ui;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.cluster.Cluster;
import com.ratchetrelay.ui.connect.ClientFactory;
import com.ratchetrelay.ui.connect.ClientKey;
import com.ratchetrelay.ui.node.ClusterHealthView;
import com.ratchetrelay.ui.node.ClusterSettingsView;
import com.ratchetrelay.ui.node.GroupView;
import com.ratchetrelay.ui.node.NodeGateway;
import com.ratchetrelay.ui.node.NodeHealthView;
import com.ratchetrelay.ui.node.NodeView;
import com.ratchetrelay.ui.rights.AclGateway;
import com.ratchetrelay.ui.rights.AclTableView;
import com.ratchetrelay.ui.rights.RuleView;
import com.ratchetrelay.ui.topic.SampleView;
import com.ratchetrelay.ui.topic.TopicGateway;
import com.ratchetrelay.ui.topic.TopicView;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A cluster in memory for whole-app tests, in place of the SDK: the client factory gives a stub
 * client that connects nowhere, and the gateways answer from what the test set. {@link #fail} makes
 * the next call of one operation throw (the SDK's real exceptions have public constructors), so the
 * problem mapping runs end to end. Operations: {@code acls}, {@code nodes}, {@code health}, {@code
 * nodeHealth}, {@code groups}, {@code settings}, {@code topics}, {@code topic}, {@code sample}.
 */
public final class FakeCluster implements ClientFactory, AclGateway, NodeGateway, TopicGateway {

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

    private void maybeFail(String operation) {
        Deque<RuntimeException> queue = failures.get(operation);

        if (queue != null && !queue.isEmpty()) {
            throw queue.poll();
        }
    }
}
