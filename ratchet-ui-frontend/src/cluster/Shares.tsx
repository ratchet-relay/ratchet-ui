import type { ReactNode } from "react";
import { Link } from "react-router";
import styles from "./cluster.module.css";
import { count } from "./format";

/** The most parts a whole shows; past it the smallest fold into one "Other" part. */
const MOST = 6;

/** One part of a whole. */
export interface Part {
    key: string;
    /** Its name, for the list and the bar's hover. */
    name: string;
    /** Its name as the list shows it, when it is more than text (an address in mono). */
    label?: ReactNode;
    amount: number;
    /** Its figures beside the name: "5 groups", "1.8 GB · 18,402 messages". */
    figures: string;
    /** Something to say after the figures: a badge for a node not OK. */
    extra?: ReactNode;
    /** Its page or its place in a list; none for a fold. */
    to?: string;
    /** Gray, as a part that is no one's (groups with no leader) rather than a series. */
    plain?: boolean;
}

/** A part with its color: a series slot, or gray. */
interface Shown extends Part {
    color: string;
    share: number;
}

interface SharesProps {
    /** What the list is, for screen readers. */
    label: string;
    parts: readonly Part[];
    /** An amount's figures, for the folded "Other" part. */
    figures: (amount: number) => string;
    /** Whether each line ends with its share; the bar's hover always gives it. Default true. */
    percents?: boolean;
}

/**
 * One whole split into parts (the dataviz skill's thin segmented bar): the bar, then each part on a
 * line with its swatch, its name and its figures and share, the largest first. A part's color
 * follows the part, not its rank (the slots go in name order), never cycled; past six parts the
 * smallest fold into "Other".
 */
export function Shares({ label, parts, figures, percents = true }: SharesProps) {
    const shown = colored(parts, figures);
    const total = shown.reduce((sum, p) => sum + p.amount, 0);
    return (
        <div className={styles.stack}>
            <div className={styles.shareBar} aria-hidden="true">
                {shown
                    .filter((p) => p.amount > 0)
                    .map((p) => (
                        <span
                            key={p.key}
                            className={styles.shareSegment}
                            title={`${p.name}: ${p.figures} (${percent(p.share)})`}
                            style={{ flexGrow: p.amount, background: p.color }}
                        />
                    ))}
            </div>
            <ul className={styles.stats} aria-label={label}>
                {shown.map((p) => (
                    <li key={p.key}>
                        <ShareRow part={p} withShare={percents && total > 0} />
                    </li>
                ))}
            </ul>
        </div>
    );
}

function ShareRow({ part, withShare }: { part: Shown; withShare: boolean }) {
    const text = (
        <>
            <span className={styles.shareName}>
                <span
                    className={styles.swatch}
                    style={{ background: part.color }}
                    aria-hidden="true"
                />
                <span className={part.to === undefined ? "" : styles.statLabel}>
                    {part.label ?? part.name}
                </span>
                {part.extra !== undefined && <> {part.extra}</>}
            </span>{" "}
            <span className={styles.shareFigures}>
                {part.figures}
                {withShare && ` · ${percent(part.share)}`}
            </span>
        </>
    );

    if (part.to === undefined) {
        return <div className={styles.stat}>{text}</div>;
    }

    return (
        <Link className={styles.stat} to={part.to}>
            {text}
        </Link>
    );
}

/** The parts, the largest first, with their colors and shares; the tail folded past six. */
function colored(parts: readonly Part[], figures: (amount: number) => string): Shown[] {
    const total = parts.reduce((sum, p) => sum + p.amount, 0);
    const sorted = [...parts].sort((a, b) => b.amount - a.amount);
    const series = sorted.filter((p) => p.plain !== true);
    const plain = sorted.filter((p) => p.plain === true);
    const room = MOST - plain.length;
    const kept = series.length > room ? series.slice(0, room - 1) : series;
    const folded = series.slice(kept.length);
    const share = (p: Part) => (total > 0 ? p.amount / total : 0);
    const slots = kept.map((p) => p.name).sort((a, b) => a.localeCompare(b));
    const shown: Shown[] = kept.map((p) => ({
        ...p,
        color: `var(--color-series-${String(slots.indexOf(p.name) + 1)})`,
        share: share(p),
    }));

    if (folded.length > 0) {
        const amount = folded.reduce((sum, p) => sum + p.amount, 0);
        const other: Part = {
            key: "other",
            name: `${count(folded.length)} others`,
            amount,
            figures: figures(amount),
        };
        shown.push({ ...other, color: "var(--color-series-other)", share: share(other) });
    }

    return [
        ...shown,
        ...plain.map((p) => ({ ...p, color: "var(--color-series-other)", share: share(p) })),
    ];
}

function percent(share: number): string {
    return `${String(Math.round(share * 100))}%`;
}
