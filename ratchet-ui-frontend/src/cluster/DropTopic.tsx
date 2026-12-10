import { useMutation, useQuery } from "@tanstack/react-query";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { SectionLoader } from "../components/Loader/Loader";
import { useToast } from "../components/Toast/Toast";
import { useClusterView } from "./ClusterFrame";
import { count, size } from "./format";
import { clusterKey } from "./queries";
import { dropTopic, useTopicsChanged, type TopicDrop } from "./topicWrites";
import { WriteFailed } from "./WriteFailed";

interface DropTopicProps {
    /** The topic to drop; null while the dialog is shut. */
    name: string | null;
    onClose: () => void;
    /** Runs once it is gone, before the lists read again: the topic's own page leaves it. */
    onDropped?: () => void;
}

/**
 * Drops a topic (the Confirms board's dialog): a dry run first shows everything it removes, then
 * the name typed again drops it.
 */
export function DropTopic({ name, onClose, onDropped }: DropTopicProps) {
    const { cluster } = useClusterView();
    const toast = useToast();
    const topicsChanged = useTopicsChanged(cluster.id);
    const shown = name ?? "";
    const impact = useQuery({
        queryKey: [...clusterKey(cluster.id), "drop", shown],
        queryFn: () => dropTopic(cluster.id, shown, true),
        enabled: name !== null,
        gcTime: 0,
        staleTime: 0,
        retry: false,
    });
    const drop = useMutation({
        mutationFn: () => dropTopic(cluster.id, shown, false),
        onSuccess: async (done) => {
            onClose();
            onDropped?.();
            toast.success("Topic dropped", droppedDetail(shown, done));
            await topicsChanged();
        },
    });
    return (
        <ConfirmDialog
            open={name !== null}
            onOpenChange={(open) => {
                if (!open) {
                    drop.reset();
                    onClose();
                }
            }}
            title={`Drop ${shown}?`}
            description="The topic and everything below goes. Readers and writers lose it at once. It cannot be undone."
            confirmLabel="Drop topic"
            typed={shown}
            busy={drop.isPending}
            error={drop.error}
            onConfirm={() => {
                drop.mutate();
            }}
        >
            {impact.isPending && <SectionLoader label="Reading what it removes" />}
            {impact.isError && <WriteFailed error={impact.error} />}
            {impact.data !== undefined && <KeyValue rows={rows(impact.data)} />}
        </ConfirmDialog>
    );
}

/** What a drop removes, as the dry run says it. */
function rows(d: TopicDrop): [string, string][] {
    const found: [string, string][] = [
        ["Messages", `${count(d.messageCount)} (${size(d.bytes)})`],
        ["Partitions", count(d.partitions)],
        ["Cursors", `${count(d.cursors)}, with ${count(d.activeConsumers)} active consumers`],
        ["ACL records naming it exactly", count(d.aclRules)],
        [
            "Transactions",
            `${count(d.preparedTransactions)} prepared, ${count(d.stagedTransactions)} staged`,
        ],
    ];

    if (d.droppedGroup !== null && d.droppedGroup !== undefined) {
        found.push([
            "Data group dropped with it",
            `${d.droppedGroup} (its last topic; ${size(d.droppedGroupBytes)} of transaction log)`,
        ]);
    }

    return found;
}

/** The success toast's line: what went, or that nobody measured it. */
function droppedDetail(name: string, done: TopicDrop): string {
    if (!done.measured) {
        return `${name} is gone; the amount removed was not measured.`;
    }

    return `${name} is gone with its ${count(done.messageCount)} messages (${size(done.bytes)}).`;
}
