import { FileText, Upload } from "lucide-react";
import { useRef, useState, type DragEvent } from "react";
import { Button } from "../Button/Button";
import { Field } from "../Field/Field";
import styles from "./FileDrop.module.css";

interface FileDropProps {
    label: string;
    /** A line under the box: what file to give, or why. */
    help?: string;
    /** What the picker offers, as an input's `accept` (".pem,.crt"); a drop is not limited by it. */
    accept?: string;
    /** The largest file taken, in bytes. */
    maxBytes: number;
    /** Checks a file its size allows (it may read it): what is wrong with it, or null. */
    check?: (file: File) => Promise<string | null> | string | null;
    /** The file taken, or null. */
    file: File | null;
    onFileChange: (file: File | null) => void;
    /** What is wrong with the file taken, from outside (the server refused it). */
    error?: string;
    disabled?: boolean;
}

/**
 * A file field as a drop zone: dropped on or picked (the box opens the picker, by keyboard too),
 * checked, then shown as one row with Remove. A wrong file is refused under the box, and the box
 * stays open. The file stays in the browser: its form reads and sends it.
 */
export function FileDrop(props: FileDropProps) {
    const { label, help, accept, maxBytes, check, file, onFileChange, error, disabled } = props;
    const input = useRef<HTMLInputElement>(null);
    const [over, setOver] = useState(false);
    const [refused, setRefused] = useState<string | undefined>(undefined);
    const take = async (candidate: File) => {
        const wrong =
            candidate.size > maxBytes
                ? `Larger than ${formatBytes(maxBytes)}`
                : ((await check?.(candidate)) ?? null);
        setRefused(wrong ?? undefined);

        if (wrong === null) {
            onFileChange(candidate);
        }
    };
    const drop = dropHandlers(disabled === true, setOver, (dropped) => void take(dropped));
    const shown = refused ?? error;
    const invalid = shown === undefined ? "" : styles.invalid;
    return (
        <Field label={label} help={help} error={shown}>
            {(control) => (
                <div className={styles.drop}>
                    <input
                        {...control}
                        ref={input}
                        type="file"
                        className={styles.input}
                        accept={accept}
                        disabled={disabled}
                        onChange={(event) => {
                            const picked = event.target.files?.[0];
                            // Empty, so picking the same file again is a change too.
                            event.target.value = "";

                            if (picked !== undefined) {
                                void take(picked);
                            }
                        }}
                    />
                    {file === null || refused !== undefined ? (
                        // A second label for the input: a click opens the picker. Its words stay out
                        // of the input's name, which is the field's label.
                        <label
                            htmlFor={control.id}
                            className={`${styles.box} ${over ? styles.over : ""} ${invalid}`}
                            {...drop}
                        >
                            <Upload aria-hidden />
                            <span aria-hidden="true">
                                Drop a file here or{" "}
                                <span className={styles.choose}>choose one</span>
                            </span>
                        </label>
                    ) : (
                        <div
                            className={`${styles.row} ${over ? styles.over : ""} ${invalid}`}
                            {...drop}
                        >
                            <FileText aria-hidden />
                            <span className={styles.name}>{file.name}</span>
                            <span className={styles.size}>{formatBytes(file.size)}</span>
                            <Button
                                variant="ghost"
                                small
                                disabled={disabled}
                                aria-label={`Remove ${file.name}`}
                                onClick={() => {
                                    onFileChange(null);
                                    input.current?.focus();
                                }}
                            >
                                Remove
                            </Button>
                        </div>
                    )}
                </div>
            )}
        </Field>
    );
}

/** A file's size for people: bytes, KB or MB, one decimal when not whole. */
export function formatBytes(bytes: number) {
    if (bytes < 1024) {
        return `${bytes} bytes`;
    }

    const [amount, unit] = bytes < 1024 * 1024 ? [bytes / 1024, "KB"] : [bytes / 1024 / 1024, "MB"];
    return `${Number.isInteger(amount) ? amount : amount.toFixed(1)} ${unit}`;
}

/** The drag and drop events of the box and the row: shows a drag over it, takes the first file. */
function dropHandlers(
    disabled: boolean,
    setOver: (over: boolean) => void,
    take: (file: File) => void,
) {
    const enter = (event: DragEvent) => {
        event.preventDefault();
        setOver(!disabled);
    };
    return {
        onDragEnter: enter,
        onDragOver: enter,
        onDragLeave: (event: DragEvent) => {
            // Leaving for a child (the icon, the text) is still over it.
            if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
                setOver(false);
            }
        },
        onDrop: (event: DragEvent) => {
            event.preventDefault();
            setOver(false);
            const dropped = event.dataTransfer.files[0];

            if (!disabled && dropped !== undefined) {
                take(dropped);
            }
        },
    };
}
