import { SelectField } from "../components/SelectField/SelectField";
import { UnitField } from "../components/UnitField/UnitField";
import styles from "./cluster.module.css";
import { options, TIME_UNITS, type Amount } from "./units";

/** A retention as a form holds it: the server's default, forever, or a time typed in a unit. */
export interface RetentionChoice {
    kind: "default" | "forever" | "time";
    time: Amount;
}

interface RetentionFieldProps {
    value: RetentionChoice;
    onChange: (value: RetentionChoice) => void;
    /**
     * Whether "Server default" is a choice. A change cannot ask for it (issue 62): there it shows
     * only as the current value.
     */
    offerDefault: boolean;
    help?: string;
    error?: string;
}

const KINDS = [
    ["forever", "Forever"],
    ["time", "A set time"],
] as const;

/** How long a topic keeps messages: a choice, and the time when it is a set one. */
export function RetentionField({
    value,
    onChange,
    offerDefault,
    help,
    error,
}: RetentionFieldProps) {
    const kinds = offerDefault ? [["default", "Server default"] as const, ...KINDS] : KINDS;
    return (
        <div className={styles.stack}>
            <SelectField
                label="Retention"
                options={kinds}
                help={value.kind === "time" ? undefined : help}
                value={value.kind}
                onChange={(e) => {
                    onChange({ ...value, kind: kindOf(e.target.value) });
                }}
            />
            {value.kind === "time" && (
                <UnitField
                    label="Keep messages for"
                    unitLabel="Retention unit"
                    help={help}
                    error={error}
                    amount={value.time.amount}
                    unit={value.time.unit}
                    units={options(TIME_UNITS)}
                    onAmountChange={(amount) => {
                        onChange({ ...value, time: { ...value.time, amount } });
                    }}
                    onUnitChange={(unit) => {
                        onChange({ ...value, time: { ...value.time, unit } });
                    }}
                />
            )}
        </div>
    );
}

function kindOf(value: string): RetentionChoice["kind"] {
    return value === "forever" || value === "time" ? value : "default";
}
