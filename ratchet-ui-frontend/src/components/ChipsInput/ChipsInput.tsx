import { X } from "lucide-react";
import { useId, useState, type KeyboardEvent } from "react";
import styles from "./ChipsInput.module.css";

interface ChipsInputProps {
    label: string;
    values: readonly string[];
    onChange: (values: string[]) => void;
    placeholder: string;
    help?: string;
    /** What a typed entry becomes (trimmed first); an empty result adds nothing. */
    normalize?: (entry: string) => string;
}

/**
 * A list of short values as chips: typing then Enter or a comma adds one (as does leaving the
 * field), and each chip's button removes it.
 */
export function ChipsInput({
    label,
    values,
    onChange,
    placeholder,
    help,
    normalize = (entry) => entry,
}: ChipsInputProps) {
    const id = useId();
    const [draft, setDraft] = useState("");

    function add() {
        const entry = normalize(draft.trim());
        setDraft("");

        if (entry !== "" && !values.includes(entry)) {
            onChange([...values, entry]);
        }
    }

    function onKeyDown(event: KeyboardEvent<HTMLInputElement>) {
        if (event.key === "Enter" || event.key === ",") {
            event.preventDefault();
            add();
        }
    }

    return (
        <div className={styles.field}>
            <label className={styles.label} htmlFor={id}>
                {label}
            </label>
            <div className={styles.chips}>
                {values.map((value) => (
                    <span key={value} className={styles.chip}>
                        {value}
                        <button
                            type="button"
                            className={styles.remove}
                            aria-label={`Remove ${value}`}
                            onClick={() => {
                                onChange(values.filter((v) => v !== value));
                            }}
                        >
                            <X aria-hidden="true" />
                        </button>
                    </span>
                ))}
                <input
                    id={id}
                    className={styles.input}
                    type="text"
                    value={draft}
                    placeholder={placeholder}
                    aria-describedby={help === undefined ? undefined : `${id}-help`}
                    onChange={(event) => {
                        setDraft(event.target.value);
                    }}
                    onKeyDown={onKeyDown}
                    onBlur={add}
                />
            </div>
            {help !== undefined && (
                <p className={styles.help} id={`${id}-help`}>
                    {help}
                </p>
            )}
        </div>
    );
}
