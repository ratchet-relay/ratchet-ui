import { useMutation } from "@tanstack/react-query";
import { useState } from "react";
import { ApiProblem } from "../api/problem";
import type { TopicSetting } from "../api/values";
import { Button } from "../components/Button/Button";
import { Card } from "../components/Card/Card";
import { ConfirmDialog } from "../components/ConfirmDialog/ConfirmDialog";
import { KeyValue } from "../components/KeyValue/KeyValue";
import { Notice } from "../components/Notice/Notice";
import { useToast } from "../components/Toast/Toast";
import { UnitField } from "../components/UnitField/UnitField";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { count, retention, size } from "./format";
import { maxMessageHelp, useMaxFrameBytes } from "./limits";
import type { Topic } from "./queries";
import { RetentionField, type RetentionChoice } from "./RetentionField";
import { alterTopic, useTopicsChanged, type TopicChange, type TopicEdit } from "./topicWrites";
import { join, options, SIZE_UNITS, split, TIME_UNITS, type Amount } from "./units";
import { WriteFailed } from "./WriteFailed";

interface Form {
    maxMessage: Amount;
    retention: RetentionChoice;
    segment: Amount;
}

type Wrong = Partial<Record<"max" | "retention" | "segment" | "form", string>>;

interface SettingsFormProps {
    topic: Topic;
    /** Reads the topic again: after someone else changed it. */
    onReload: () => void;
}

/**
 * A topic's settings as a form, for an admin of the topic (the canvas's Topic, Settings card): the
 * max message size, the retention and the segment size. Preview change shows what the change does;
 * Apply makes it, after the Confirms board's dialog when it removes data or lowers a limit. Keyed
 * by the settings version, so a change read back starts a new form.
 */
export function SettingsForm({ topic, onReload }: SettingsFormProps) {
    const { cluster, me } = useClusterView();
    const toast = useToast();
    const topicsChanged = useTopicsChanged(cluster.id);
    const maxFrame = useMaxFrameBytes(cluster.id, me, true);
    const [form, setForm] = useState<Form>(() => formOf(topic));
    const [wrong, setWrong] = useState<Wrong>({});
    const [preview, setPreview] = useState<TopicChange | null>(null);
    const [confirming, setConfirming] = useState<TopicChange | null>(null);
    const call = (body: TopicEdit, dryRun: boolean) =>
        alterTopic(cluster.id, topic.name, body, dryRun);
    const previewing = useMutation({
        mutationFn: (body: TopicEdit) => call(body, true),
        onSuccess: setPreview,
    });
    const applying = useMutation({
        mutationFn: (body: TopicEdit) => call(body, false),
        onSuccess: async (done) => {
            setConfirming(null);
            toast.success("Settings saved", savedDetail(topic.name, done));
            await topicsChanged();
        },
        onError: (error) => {
            if (error instanceof ApiProblem && error.is("confirmReduction")) {
                setConfirming(error.body.impact ?? null);
            }
        },
    });
    const busy = previewing.isPending || applying.isPending;
    const change = (next: Partial<Form>) => {
        setForm({ ...form, ...next });
        setWrong({});
        setPreview(null);
        previewing.reset();
        applying.reset();
    };
    // The request of the form as it stands, or null after marking what is wrong.
    const edit = (): TopicEdit | null => {
        const found = check(form, topic);
        setWrong(found);
        return Object.keys(found).length === 0 ? request(form, topic) : null;
    };
    const runPreview = () => {
        const body = edit();

        if (body !== null) {
            previewing.mutate(body);
        }
    };
    const apply = () => {
        const body = edit();

        if (body === null) {
            return;
        }

        // A preview of this very change that lowers something: ask first, one call fewer.
        if (preview !== null && preview.reductions.length > 0) {
            setConfirming(preview);
        } else {
            applying.mutate(body);
        }
    };
    const confirm = () => {
        const body = edit();

        if (body !== null) {
            applying.mutate({ ...body, confirmReductions: true });
        }
    };
    const failure = previewing.error ?? (confirming === null ? applying.error : null);
    return (
        <Card title="Settings">
            <form
                className={styles.form}
                noValidate
                onSubmit={(e) => {
                    e.preventDefault();
                    apply();
                }}
            >
                <UnitField
                    label="Max message size"
                    unitLabel="Max message size unit"
                    help={maxMessageHelp(maxFrame, false)}
                    error={wrong.max}
                    amount={form.maxMessage.amount}
                    unit={form.maxMessage.unit}
                    units={options(SIZE_UNITS)}
                    disabled={busy}
                    onAmountChange={(amount) => {
                        change({ maxMessage: { ...form.maxMessage, amount } });
                    }}
                    onUnitChange={(unit) => {
                        change({ maxMessage: { ...form.maxMessage, unit } });
                    }}
                />
                <RetentionField
                    value={form.retention}
                    offerDefault={topic.retentionMs === null}
                    help={retentionHelp(topic)}
                    error={wrong.retention}
                    onChange={(value) => {
                        change({ retention: value });
                    }}
                />
                <UnitField
                    label="Segment size"
                    unitLabel="Segment size unit"
                    error={wrong.segment}
                    amount={form.segment.amount}
                    unit={form.segment.unit}
                    units={options(SIZE_UNITS)}
                    disabled={busy}
                    onAmountChange={(amount) => {
                        change({ segment: { ...form.segment, amount } });
                    }}
                    onUnitChange={(unit) => {
                        change({ segment: { ...form.segment, unit } });
                    }}
                />
                <p className={styles.muted}>Settings version {String(topic.settingsVersion)}</p>
                {wrong.form !== undefined && (
                    <Notice tone="info" live>
                        {wrong.form}
                    </Notice>
                )}
                {preview !== null && <Preview change={preview} />}
                {failure !== null && <WriteFailed error={failure} onReload={onReload} />}
                <div className={styles.formActions}>
                    <Button onClick={runPreview} busy={previewing.isPending} disabled={busy}>
                        Preview change
                    </Button>
                    <Button
                        variant="primary"
                        type="submit"
                        busy={applying.isPending && confirming === null}
                        disabled={busy}
                    >
                        Apply
                    </Button>
                </div>
            </form>
            <ConfirmDialog
                open={confirming !== null}
                onOpenChange={(open) => {
                    if (!open) {
                        setConfirming(null);
                        applying.reset();
                    }
                }}
                {...confirmWords(topic.name, confirming)}
                busy={applying.isPending}
                error={confirming === null ? null : applying.error}
                onConfirm={confirm}
            >
                {confirming !== null && <Impact change={confirming} />}
            </ConfirmDialog>
        </Card>
    );
}

/** The form of a topic's current settings. */
function formOf(topic: Topic): Form {
    const ms = topic.retentionMs;
    let kind: RetentionChoice["kind"] = "time";

    if (ms === null || ms === undefined) {
        kind = "default";
    } else if (ms < 0) {
        kind = "forever";
    }

    return {
        maxMessage: split(topic.maxMessageBytes, SIZE_UNITS),
        retention: {
            kind,
            time: kind === "time" ? split(ms ?? 0, TIME_UNITS) : { amount: "", unit: "days" },
        },
        segment: split(topic.segmentBytes, SIZE_UNITS),
    };
}

function retentionHelp(topic: Topic): string {
    return `Now ${retention(topic.retentionMs)}. Shorter retention removes data at once.`;
}

/** What is wrong with the form; empty when nothing is. */
function check(form: Form, topic: Topic): Wrong {
    const wrong: Wrong = {};

    if (join(form.maxMessage, SIZE_UNITS) === null) {
        wrong.max = "A whole number, 1 or more.";
    }

    if (form.retention.kind === "time" && join(form.retention.time, TIME_UNITS) === null) {
        wrong.retention = "A whole number, 1 or more.";
    }

    if (join(form.segment, SIZE_UNITS) === null) {
        wrong.segment = "A whole number, 1 or more.";
    }

    if (Object.keys(wrong).length === 0 && Object.keys(request(form, topic)).length === 1) {
        wrong.form = "Nothing to change: the settings are as they are now.";
    }

    return wrong;
}

/** The change of a checked form: the version read, and only the settings that differ. */
function request(form: Form, topic: Topic): TopicEdit {
    const body: TopicEdit = { settingsVersion: topic.settingsVersion };
    const max = join(form.maxMessage, SIZE_UNITS);
    const segment = join(form.segment, SIZE_UNITS);
    const kept = retentionOf(form.retention);

    if (max !== null && max !== topic.maxMessageBytes) {
        body.maxMessageBytes = max;
    }

    if (segment !== null && segment !== topic.segmentBytes) {
        body.segmentBytes = segment;
    }

    if (kept !== null && kept !== topic.retentionMs) {
        body.retentionMs = kept;
    }

    return body;
}

/** The retention to ask for, in milliseconds; null for no change (the server's default stays). */
function retentionOf(choice: RetentionChoice): number | null {
    if (choice.kind === "forever") {
        return -1;
    }

    return choice.kind === "time" ? join(choice.time, TIME_UNITS) : null;
}

const SETTING_NAMES: Record<TopicSetting, string> = {
    retention: "Retention",
    maxMessageBytes: "Max message size",
    segmentBytes: "Segment size",
};

/** Each setting a change names, as "7 days → 3 days". */
function changes(change: TopicChange): [string, string][] {
    const { old, new: updated } = change;
    const shown: Record<TopicSetting, [string, string]> = {
        retention: [retention(old.retentionMs), retention(updated.retentionMs)],
        maxMessageBytes: [size(old.maxMessageBytes), size(updated.maxMessageBytes)],
        segmentBytes: [size(old.segmentBytes), size(updated.segmentBytes)],
    };
    return change.changed.flatMap((name) => {
        const pair = name in shown ? shown[name as TopicSetting] : undefined;
        return pair === undefined
            ? []
            : [
                  [SETTING_NAMES[name as TopicSetting], `${pair[0]} → ${pair[1]}`] as [
                      string,
                      string,
                  ],
              ];
    });
}

/** What a dry run says the change does. */
function Preview({ change }: { change: TopicChange }) {
    const removes = change.reductions.includes("retention");
    return (
        <Notice
            tone={change.reductions.length > 0 ? "warning" : "info"}
            title="What this changes"
            live
        >
            <div className={styles.stack}>
                <KeyValue rows={changes(change)} />
                {removes && (
                    <p className={styles.plain}>
                        Applying removes at once {count(change.removedMessages)} messages,{" "}
                        {size(change.removedBytes)} in {count(change.removedFiles)} segment files.
                    </p>
                )}
                {change.reductions.includes("maxMessageBytes") && (
                    <p className={styles.plain}>
                        Messages larger than the new limit are refused from now on.
                    </p>
                )}
            </div>
        </Notice>
    );
}

/** The confirm dialog's list: each change, and what goes. */
function Impact({ change }: { change: TopicChange }) {
    const rows = changes(change);

    if (change.reductions.includes("retention")) {
        rows.push(
            ["Messages removed", count(change.removedMessages)],
            ["Size removed", `${size(change.removedBytes)} in ${count(change.removedFiles)} files`],
        );
    }

    return <KeyValue rows={rows} />;
}

/** The confirm dialog's words: data removed (a shorter retention), else a lower limit. */
function confirmWords(name: string, change: TopicChange | null) {
    if (change?.reductions.includes("retention") === false) {
        return {
            title: `Lower the limits of ${name}?`,
            description: "Messages over the new limits are refused from now on.",
            confirmLabel: "Apply",
        };
    }

    return {
        title: `Remove data from ${name}?`,
        description:
            "This change lowers a limit. The server removes what falls outside it at once; it cannot be undone.",
        confirmLabel: "Apply and remove data",
    };
}

/** The success toast's line: what the change removed, or that nobody measured it. */
function savedDetail(name: string, done: TopicChange): string {
    if (!done.reductions.includes("retention")) {
        return `${name} is at settings version ${String(done.settingsVersion)}.`;
    }

    if (!done.measured) {
        return `${name}: data was removed; the amount was not measured.`;
    }

    return `${name}: ${count(done.removedMessages)} messages removed (${size(done.removedBytes)}).`;
}
