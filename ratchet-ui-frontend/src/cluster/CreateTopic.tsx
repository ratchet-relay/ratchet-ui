import { useMutation } from "@tanstack/react-query";
import { useState } from "react";
import { useNavigate } from "react-router";
import type { TopicEncryption } from "../api/values";
import { Button } from "../components/Button/Button";
import { Checkbox } from "../components/Checkbox/Checkbox";
import { ChipsInput } from "../components/ChipsInput/ChipsInput";
import { FormDialog } from "../components/FormDialog/FormDialog";
import { SelectField } from "../components/SelectField/SelectField";
import { TextField } from "../components/TextField/TextField";
import { useToast } from "../components/Toast/Toast";
import { UnitField } from "../components/UnitField/UnitField";
import styles from "./cluster.module.css";
import { useClusterView } from "./ClusterFrame";
import { useGroups, type Me } from "./queries";
import { mayRead } from "./rights";
import { createTopic, useTopicsChanged, type TopicCreate } from "./topicWrites";
import { RetentionField, type RetentionChoice } from "./RetentionField";
import { maxMessageHelp, useMaxFrameBytes } from "./limits";
import { join, options, SIZE_UNITS, TIME_UNITS, wholeNumber, type Amount } from "./units";
import { WriteFailed } from "./WriteFailed";

/** The group select's value for a new group, which no group name can be. */
const NEW_GROUP = " new";

interface Form {
    name: string;
    /** A group's name, "" for the server's default, or {@link NEW_GROUP}. */
    group: string;
    /** The new group's name, or the typed group where the groups cannot be read. */
    groupName: string;
    /** Where the groups cannot be read: whether the typed group is a new one. */
    newGroup: boolean;
    partitions: string;
    retention: RetentionChoice;
    maxMessage: Amount;
    segment: Amount;
    encryption: TopicEncryption;
    extensions: string[];
}

const EMPTY: Form = {
    name: "",
    group: "",
    groupName: "",
    newGroup: false,
    partitions: "",
    retention: { kind: "default", time: { amount: "", unit: "days" } },
    maxMessage: { amount: "", unit: "MB" },
    segment: { amount: "", unit: "MB" },
    encryption: "serverDefault",
    extensions: [],
};

type Wrong = Partial<
    Record<"name" | "group" | "partitions" | "retention" | "max" | "segment", string>
>;

interface CreateTopicProps {
    open: boolean;
    onOpenChange: (open: boolean) => void;
}

/**
 * Creates a topic (the canvas's Create topic, without its dry run: the SDK has no preview of a
 * create, so the server's answer is the check). Opens the new topic once created.
 */
export function CreateTopic({ open, onOpenChange }: CreateTopicProps) {
    // A new form each time it opens.
    return <CreateForm key={open ? "open" : "shut"} open={open} onOpenChange={onOpenChange} />;
}

function CreateForm({ open, onOpenChange }: CreateTopicProps) {
    const { cluster, me } = useClusterView();
    const navigate = useNavigate();
    const toast = useToast();
    const topicsChanged = useTopicsChanged(cluster.id);
    const [form, setForm] = useState<Form>(EMPTY);
    const [wrong, setWrong] = useState<Wrong>({});
    const [more, setMore] = useState(false);
    const groups = useGroups(cluster.id, open && mayRead(me, "groups"));
    const maxFrame = useMaxFrameBytes(cluster.id, me, open);
    const listed = groups.data?.groups.filter((g) => !g.cluster).map((g) => g.name);
    const create = useMutation({
        mutationFn: (body: TopicCreate) => createTopic(cluster.id, body),
        onSuccess: async (topic) => {
            await topicsChanged();
            onOpenChange(false);
            toast.success("Topic created", `${topic.name} on ${cluster.name}.`);
            void navigate(`/c/${String(cluster.id)}/topics/${encodeURIComponent(topic.name)}`);
        },
    });
    const change = (next: Partial<Form>) => {
        setForm({ ...form, ...next });
        setWrong({});
        create.reset();
    };
    const submit = () => {
        const found = check(form, listed !== undefined);
        setWrong(found);

        if (Object.keys(found).length === 0) {
            create.mutate(request(form, listed !== undefined));
        }
    };
    return (
        <FormDialog
            open={open}
            onOpenChange={onOpenChange}
            title="Create topic"
            description={`On ${cluster.name}. What you leave empty takes the server's default.`}
            submitLabel="Create topic"
            onSubmit={submit}
            busy={create.isPending}
        >
            <TextField
                data-first-focus
                label="Name"
                help={nameHelp(me)}
                error={wrong.name}
                value={form.name}
                autoComplete="off"
                spellCheck={false}
                onChange={(e) => {
                    change({ name: e.target.value });
                }}
            />
            <GroupField form={form} listed={listed} wrong={wrong.group} onChange={change} />
            <TextField
                label="Partitions"
                inputMode="numeric"
                placeholder="Server default"
                error={wrong.partitions}
                value={form.partitions}
                onChange={(e) => {
                    change({ partitions: e.target.value });
                }}
            />
            <RetentionField
                value={form.retention}
                offerDefault
                error={wrong.retention}
                onChange={(retention) => {
                    change({ retention });
                }}
            />
            <UnitField
                label="Max message size"
                unitLabel="Max message size unit"
                placeholder="Server default"
                help={maxMessageHelp(maxFrame)}
                error={wrong.max}
                amount={form.maxMessage.amount}
                unit={form.maxMessage.unit}
                units={options(SIZE_UNITS)}
                onAmountChange={(amount) => {
                    change({ maxMessage: { ...form.maxMessage, amount } });
                }}
                onUnitChange={(unit) => {
                    change({ maxMessage: { ...form.maxMessage, unit } });
                }}
            />
            <UnitField
                label="Segment size"
                unitLabel="Segment size unit"
                placeholder="Server default"
                error={wrong.segment}
                amount={form.segment.amount}
                unit={form.segment.unit}
                units={options(SIZE_UNITS)}
                onAmountChange={(amount) => {
                    change({ segment: { ...form.segment, amount } });
                }}
                onUnitChange={(unit) => {
                    change({ segment: { ...form.segment, unit } });
                }}
            />
            {more ? (
                <More form={form} onChange={change} />
            ) : (
                <div>
                    <Button
                        small
                        variant="ghost"
                        onClick={() => {
                            setMore(true);
                        }}
                    >
                        Encryption and extensions
                    </Button>
                </div>
            )}
            {create.isError && <WriteFailed error={create.error} />}
        </FormDialog>
    );
}

/** The names a topic admin may create under, else the rule for names. */
function nameHelp(me: Me): string {
    const rule = "Letters, digits, dots, dashes. Dots group topics in filters and ACL patterns.";

    if (!me.rightsKnown || me.admin || me.can.topicAdmin.includes("*")) {
        return rule;
    }

    return `You can create topics under ${me.can.topicAdmin.join(", ")}. ${rule}`;
}

interface GroupFieldProps {
    form: Form;
    /** The data groups, when the certificate may read them. */
    listed: string[] | undefined;
    wrong: string | undefined;
    onChange: (next: Partial<Form>) => void;
}

/** The data group: a choice from the cluster's groups, else typed. */
function GroupField({ form, listed, wrong, onChange }: GroupFieldProps) {
    if (listed === undefined) {
        return (
            <>
                <TextField
                    label="Group"
                    placeholder="Server default"
                    help="A data group by name; empty for the server's default."
                    error={wrong}
                    value={form.groupName}
                    onChange={(e) => {
                        onChange({ groupName: e.target.value });
                    }}
                />
                <Checkbox
                    checked={form.newGroup}
                    onCheckedChange={(newGroup) => {
                        onChange({ newGroup });
                    }}
                >
                    Create this group with the topic
                </Checkbox>
            </>
        );
    }

    const choices = [
        ["", "Server default"] as const,
        ...[...listed].sort().map((g) => [g, g] as const),
        [NEW_GROUP, "New group"] as const,
    ];
    return (
        <>
            <SelectField
                label="Group"
                options={choices}
                value={form.group}
                onChange={(e) => {
                    onChange({ group: e.target.value });
                }}
            />
            {form.group === NEW_GROUP && (
                <TextField
                    label="New group name"
                    error={wrong}
                    value={form.groupName}
                    autoComplete="off"
                    onChange={(e) => {
                        onChange({ groupName: e.target.value });
                    }}
                />
            )}
        </>
    );
}

/** Encryption and extensions, shown on request: most topics take the defaults. */
function More({ form, onChange }: { form: Form; onChange: (next: Partial<Form>) => void }) {
    return (
        <div className={styles.form}>
            <SelectField
                label="Encryption at rest"
                options={ENCRYPTION}
                value={form.encryption}
                onChange={(e) => {
                    onChange({ encryption: encryptionOf(e.target.value) });
                }}
            />
            <ChipsInput
                label="Extensions"
                placeholder="protobuf"
                help="Extensions to enable, by name; each node must have them."
                values={form.extensions}
                onChange={(extensions) => {
                    onChange({ extensions });
                }}
            />
        </div>
    );
}

const ENCRYPTION: readonly (readonly [TopicEncryption, string])[] = [
    ["serverDefault", "Server default"],
    ["on", "Encrypted"],
    ["off", "Not encrypted"],
];

function encryptionOf(value: string): TopicEncryption {
    return value === "on" || value === "off" ? value : "serverDefault";
}

/** What is wrong with the form before it is sent; empty when nothing is. */
function check(form: Form, listed: boolean): Wrong {
    const wrong: Wrong = {};

    if (form.name.trim() === "") {
        wrong.name = "Give the topic a name.";
    }

    const newGroup = listed ? form.group === NEW_GROUP : form.newGroup;

    if (newGroup && form.groupName.trim() === "") {
        wrong.group = "Give the new group a name.";
    }

    if (form.partitions.trim() !== "" && wholeNumber(form.partitions) === null) {
        wrong.partitions = "A whole number, 1 or more.";
    }

    if (form.retention.kind === "time" && join(form.retention.time, TIME_UNITS) === null) {
        wrong.retention = "A whole number, 1 or more.";
    }

    if (form.maxMessage.amount.trim() !== "" && join(form.maxMessage, SIZE_UNITS) === null) {
        wrong.max = "A whole number, 1 or more.";
    }

    if (form.segment.amount.trim() !== "" && join(form.segment, SIZE_UNITS) === null) {
        wrong.segment = "A whole number, 1 or more.";
    }

    return wrong;
}

/** The request of a checked form: only what the user set. */
function request(form: Form, listed: boolean): TopicCreate {
    const body: TopicCreate = { name: form.name.trim() };
    const groupName = form.groupName.trim();

    if (listed && form.group === NEW_GROUP) {
        body.createGroup = groupName;
    } else if (listed && form.group !== "") {
        body.group = form.group;
    } else if (!listed && groupName !== "") {
        body[form.newGroup ? "createGroup" : "group"] = groupName;
    }

    const partitions = form.partitions.trim();

    if (partitions !== "") {
        body.partitions = Number(partitions);
    }

    if (form.retention.kind !== "default") {
        body.retentionMs =
            form.retention.kind === "forever" ? -1 : join(form.retention.time, TIME_UNITS);
    }

    if (form.maxMessage.amount.trim() !== "") {
        body.maxMessageBytes = join(form.maxMessage, SIZE_UNITS);
    }

    if (form.segment.amount.trim() !== "") {
        body.segmentBytes = join(form.segment, SIZE_UNITS);
    }

    if (form.encryption !== "serverDefault") {
        body.encryption = form.encryption;
    }

    if (form.extensions.length > 0) {
        body.extensions = form.extensions;
    }

    return body;
}
