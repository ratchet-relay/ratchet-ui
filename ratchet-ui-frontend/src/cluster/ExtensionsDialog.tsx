import { useMutation } from "@tanstack/react-query";
import { useState } from "react";
import { ChipsInput } from "../components/ChipsInput/ChipsInput";
import { FormDialog } from "../components/FormDialog/FormDialog";
import { Notice } from "../components/Notice/Notice";
import { useToast } from "../components/Toast/Toast";
import { useClusterView } from "./ClusterFrame";
import { count } from "./format";
import type { Topic } from "./queries";
import {
    changeExtensions,
    useTopicsChanged,
    type ExtensionChange,
    type ExtensionEdit,
} from "./topicWrites";
import { WriteFailed } from "./WriteFailed";

interface ExtensionsDialogProps {
    topic: Topic;
    open: boolean;
    onOpenChange: (open: boolean) => void;
    /** Reads the topic again: after someone else changed it. */
    onReload: () => void;
}

/**
 * Enables and disables a topic's extensions (the canvas's Extensions, without its Schema version,
 * which the API does not have): the enabled list to edit, then a check that says what the change
 * does, then Save with the extension version read.
 */
export function ExtensionsDialog(props: ExtensionsDialogProps) {
    // A new form each time it opens.
    return <ExtensionsForm key={props.open ? "open" : "shut"} {...props} />;
}

function ExtensionsForm({ topic, open, onOpenChange, onReload }: ExtensionsDialogProps) {
    const { cluster } = useClusterView();
    const toast = useToast();
    const topicsChanged = useTopicsChanged(cluster.id);
    const [wanted, setWanted] = useState<string[]>(topic.extensions);
    const [checked, setChecked] = useState<ExtensionChange | null>(null);
    const edit: ExtensionEdit = {
        extensionVersion: topic.extensionVersion,
        enable: wanted.filter((e) => !topic.extensions.includes(e)),
        disable: topic.extensions.filter((e) => !wanted.includes(e)),
    };
    const unchanged = edit.enable?.length === 0 && edit.disable?.length === 0;
    const save = useMutation({
        mutationFn: (dryRun: boolean) => changeExtensions(cluster.id, topic.name, edit, dryRun),
        onSuccess: async (done) => {
            if (done.dryRun) {
                setChecked(done);
                return;
            }

            onOpenChange(false);
            toast.success(
                "Extensions saved",
                `${topic.name} is at extension version ${String(done.extensionVersion)}.`,
            );
            await topicsChanged();
        },
    });
    return (
        <FormDialog
            open={open}
            onOpenChange={onOpenChange}
            title={`Extensions of ${topic.name}`}
            description={`Extension version ${String(topic.extensionVersion)}. Changes apply only if nobody else changed them first.`}
            submitLabel={checked === null ? "Check change" : "Save extensions"}
            onSubmit={() => {
                save.mutate(checked === null);
            }}
            busy={save.isPending}
        >
            <ChipsInput
                label="Enabled extensions"
                placeholder="Add by name"
                help="Each node must have an extension before a topic enables it."
                values={wanted}
                onChange={(values) => {
                    setWanted(values);
                    setChecked(null);
                    save.reset();
                }}
            />
            {unchanged && checked === null && !save.isError && (
                <p>Add or remove an extension, then check the change.</p>
            )}
            {checked !== null && (
                <Notice tone="info" title="What this changes" live>
                    Adds {count(checked.added)}, removes {count(checked.removed)}:{" "}
                    {count(checked.enabledCount)} enabled after.
                </Notice>
            )}
            {save.isError && <WriteFailed error={save.error} onReload={onReload} />}
        </FormDialog>
    );
}
