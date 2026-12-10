import { useState } from "react";
import { useParams } from "react-router";
import { ApiProblem } from "../api/problem";
import { Badge } from "../components/Badge/Badge";
import { ButtonLink } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { AclTable } from "./AclTable";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count, retention, size } from "./format";
import { SampleMessage } from "./SampleMessage";
import { PageHead } from "./PageHead";
import {
    SAMPLE_BYTES,
    useTopic,
    useTopicAcls,
    useTopicSample,
    type Me,
    type Topic as TopicInfo,
} from "./queries";
import { Reading } from "./Reading";
import { Refresh } from "./Refresh";
import { mayListTopics, NO_ACLS, NO_TOPICS, viewOf } from "./rights";

/**
 * One topic (the canvas's Topic, its changes left for F6): its details and settings, what the
 * user's certificate may do on it, a sample message where the certificate may consume it, and the
 * ACL records that cover it.
 */
export function Topic() {
    const { cluster, me } = useClusterView();
    const name = useParams().name ?? "";
    const topicsPath = `/c/${String(cluster.id)}/topics`;
    const allowed = mayListTopics(me);
    const topic = useTopic(cluster.id, name, allowed);
    const [budget, setBudget] = useState(SAMPLE_BYTES);
    const read = topic.data;
    // Where the cluster does not say the rights, ask anyway and let its answer decide.
    const consumes = read !== undefined && (read.can.consume || !me.rightsKnown);
    const sample = useTopicSample(cluster.id, name, budget, consumes);
    const acls = useTopicAcls(cluster.id, name, read !== undefined);
    const ran = allowed
        ? [topic, ...(consumes ? [sample] : []), ...(read === undefined ? [] : [acls])]
        : [];
    const head = (
        <PageHead
            title={name}
            parent={{ label: "Topics", to: topicsPath }}
            actions={<Refresh queries={ran} />}
        />
    );

    if (topic.error instanceof ApiProblem && topic.error.is("notFound")) {
        return (
            <div className={styles.page}>
                {head}
                <EmptyState
                    size="page"
                    title={`No topic ${name}`}
                    text={`It does not exist on ${cluster.name}, or your certificate may not see it.`}
                    action={<ButtonLink to={topicsPath}>All topics</ButtonLink>}
                />
            </div>
        );
    }

    return (
        <div className={styles.page}>
            {head}
            <Reading
                query={topic}
                allowed={allowed}
                loading="Loading the topic"
                withheld={
                    <Card title="Details">
                        <p className={styles.muted}>{NO_TOPICS}</p>
                    </Card>
                }
            >
                {(t) => (
                    <>
                        <div className={styles.columns}>
                            <Details topic={t} />
                            <TopicSettings topic={t} />
                        </div>
                        <YourRights topic={t} me={me} />
                        <SampleMessage
                            topic={t}
                            sample={sample}
                            allowed={consumes}
                            budget={budget}
                            onLoadMore={setBudget}
                        />
                        <Reading
                            query={acls}
                            allowed
                            loading="Loading ACL records"
                            withheld={<AclTable title={ACL_TITLE} rules={[]} empty={NO_ACLS} />}
                        >
                            {(table) => (
                                <AclTable
                                    title={ACL_TITLE}
                                    description={`Records whose topic pattern covers ${t.name}. View: ${viewOf(table.view).name}.`}
                                    rules={table.rules}
                                    empty="No record you can see covers this topic."
                                />
                            )}
                        </Reading>
                    </>
                )}
            </Reading>
        </div>
    );
}

const ACL_TITLE = "ACL records for this topic";

function Details({ topic }: { topic: TopicInfo }) {
    return (
        <Card title="Details">
            <KeyValue
                rows={[
                    ["Topic ID", <span className={styles.mono}>{String(topic.id)}</span>],
                    ["Group", topic.group],
                    ["Partitions", count(topic.partitions)],
                    ["Messages", count(topic.messageCount)],
                    ["Encryption", topic.encrypted ? "Encrypted at rest" : "Not encrypted"],
                    ["Extensions", extensions(topic)],
                ]}
            />
        </Card>
    );
}

/** The extensions enabled and their version: "protobuf · v3", or None. */
function extensions(topic: TopicInfo): string {
    if (topic.extensions.length === 0) {
        return "None";
    }

    return `${topic.extensions.join(", ")} · v${String(topic.extensionVersion)}`;
}

/** The topic's settings, read only here. */
function TopicSettings({ topic }: { topic: TopicInfo }) {
    return (
        <Card title="Settings">
            <KeyValue
                rows={[
                    ["Max message size", size(topic.maxMessageBytes)],
                    ["Retention", retention(topic.retentionMs)],
                    ["Segment size", size(topic.segmentBytes)],
                    ["Settings version", String(topic.settingsVersion)],
                ]}
            />
        </Card>
    );
}

/** What the user's rules allow on the topic, as the ACL actions they hold. */
function YourRights({ topic, me }: { topic: TopicInfo; me: Me }) {
    const held = (["admin", "publish", "consume"] as const).filter((a) => topic.can[a]);
    let shown;

    if (!me.rightsKnown) {
        shown = <p className={styles.muted}>Unknown: this cluster does not list rights.</p>;
    } else if (held.length === 0) {
        shown = <p className={styles.muted}>None</p>;
    } else {
        shown = (
            <span className={styles.inline}>
                {held.map((a) => (
                    <Badge key={a} tone="success">
                        {a}
                    </Badge>
                ))}
            </span>
        );
    }

    return (
        <Card title="Your rights" description="What your certificate may do on this topic.">
            {shown}
        </Card>
    );
}
