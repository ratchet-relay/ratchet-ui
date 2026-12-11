import { useState } from "react";
import { useNavigate, useParams } from "react-router";
import { ApiProblem } from "../api/problem";
import { Badge } from "../components/Badge/Badge";
import { Button, ButtonLink } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { EmptyState } from "../components/EmptyState/EmptyState";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { AclTable } from "./AclTable";
import { countKnown } from "./attention";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { DropTopic } from "./DropTopic";
import { ExtensionsDialog } from "./ExtensionsDialog";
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
import { mayAdminister, mayListTopics, NO_ACLS, NO_TOPICS, viewOf } from "./rights";
import { SettingsForm } from "./SettingsForm";
import { MessageCount, useGroupReads } from "./Unsure";

/**
 * One topic (the canvas's Topic): its details and settings, what the user's certificate may do on
 * it, a sample message where the certificate may consume it, and the ACL records that cover it. An
 * admin of the topic changes its settings and extensions here, and drops it from the Danger zone.
 */
export function Topic() {
    const { cluster, me } = useClusterView();
    const navigate = useNavigate();
    const name = useParams().name ?? "";
    const [editing, setEditing] = useState(false);
    const [dropping, setDropping] = useState(false);
    const topicsPath = `/c/${String(cluster.id)}/topics`;
    const allowed = mayListTopics(me);
    const topic = useTopic(cluster.id, name, allowed);
    const [budget, setBudget] = useState(SAMPLE_BYTES);
    const where = useGroupReads();
    const read = topic.data;
    // Where the cluster does not say the rights, ask anyway and let its answer decide.
    const consumes = read !== undefined && (read.can.consume || !me.rightsKnown);
    const sample = useTopicSample(cluster.id, name, budget, consumes);
    const acls = useTopicAcls(cluster.id, name, read !== undefined);
    const ran = allowed
        ? [topic, ...(consumes ? [sample] : []), ...(read === undefined ? [] : [acls])]
        : [];
    const reload = () => {
        void topic.refetch();
    };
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
                            <Details
                                topic={t}
                                known={countKnown(t, where)}
                                onChangeExtensions={
                                    mayAdminister(me, t)
                                        ? () => {
                                              setEditing(true);
                                          }
                                        : undefined
                                }
                            />
                            {mayAdminister(me, t) ? (
                                <SettingsForm key={t.settingsVersion} topic={t} onReload={reload} />
                            ) : (
                                <TopicSettings topic={t} />
                            )}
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
                        {mayAdminister(me, t) && (
                            <DangerZone
                                topic={t}
                                known={countKnown(t, where)}
                                onDrop={() => {
                                    setDropping(true);
                                }}
                            />
                        )}
                        <ExtensionsDialog
                            topic={t}
                            open={editing}
                            onOpenChange={setEditing}
                            onReload={reload}
                        />
                    </>
                )}
            </Reading>
            <DropTopic
                name={dropping ? name : null}
                onClose={() => {
                    setDropping(false);
                }}
                onDropped={() => {
                    void navigate(topicsPath);
                }}
            />
        </div>
    );
}

interface DangerZoneProps {
    topic: TopicInfo;
    /** Whether the message count stands (`countKnown`). */
    known: boolean;
    onDrop: () => void;
}

/** The topic's drop, apart from everything else on the page. */
function DangerZone({ topic, known, onDrop }: DangerZoneProps) {
    const messages = known ? `its ${count(topic.messageCount)} messages` : "its messages";
    return (
        <Card title="Danger zone">
            <div className={styles.stack}>
                <p className={styles.muted}>
                    Removes the topic, {messages} and its cursors. You see everything it removes
                    before you confirm.
                </p>
                <div>
                    <Button variant="dangerOutline" onClick={onDrop}>
                        Drop this topic
                    </Button>
                </div>
            </div>
        </Card>
    );
}

const ACL_TITLE = "ACL records for this topic";

interface DetailsProps {
    topic: TopicInfo;
    /** Whether the message count stands (`countKnown`). */
    known: boolean;
    /** Opens the extensions dialog; without it, no Change button. */
    onChangeExtensions: (() => void) | undefined;
}

function Details({ topic, known, onChangeExtensions }: DetailsProps) {
    const shown =
        onChangeExtensions === undefined ? (
            extensions(topic)
        ) : (
            <span className={styles.inline}>
                {extensions(topic)}
                <Button small variant="ghost" onClick={onChangeExtensions}>
                    Change
                </Button>
            </span>
        );
    return (
        <Card title="Details">
            <KeyValue
                rows={[
                    ["Topic ID", <span className={styles.mono}>{String(topic.id)}</span>],
                    ["Group", topic.group],
                    ["Partitions", count(topic.partitions)],
                    ["Messages", <MessageCount topic={topic} known={known} />],
                    ["Encryption", topic.encrypted ? "Encrypted at rest" : "Not encrypted"],
                    ["Extensions", shown],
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
