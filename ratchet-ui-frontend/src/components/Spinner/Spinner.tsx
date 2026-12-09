import styles from "./Spinner.module.css";

/** The small mark's gear (`assets/brand/small-on-*.svg`), turning about its hole at (44, 56). */
const GEAR =
    "M58.7 35.8 L64.0 28.5 L67.8 48.3 L76.3 45.5 L67.8 63.7 L76.3 66.5 L58.7 76.2 L64.0 83.5 " +
    "L44.0 81.0 L44.0 90.0 L29.3 76.2 L24.0 83.5 L20.2 63.7 L11.7 66.5 L20.2 48.3 L11.7 45.5 " +
    "L29.3 35.8 L24.0 28.5 L44.0 31.0 L44.0 22.0 Z M53 56 A9 9 0 1 0 35 56 A9 9 0 1 0 53 56 Z";

/** The small mark's pawl, which stays still. */
const PAWL = "M62.5 14.0 L56.4 34.4 L58.8 35.6 L71.5 18.4 Z";

/** Inline: in a button or beside words, as tall as the text. Section: where a section's content goes. */
export type SpinnerSize = "inline" | "section";

/**
 * A short wait: the small mark's gear turning, its pawl still. The gear takes the text's color (a
 * primary button's white too); the pawl is the mark's amber. Still for reduced motion. The words
 * beside it, or a label, say what runs.
 */
export function Spinner({ size = "inline" }: { size?: SpinnerSize }) {
    return (
        <svg
            className={`${styles.spinner} ${styles[size]}`}
            viewBox="0 0 100 100"
            aria-hidden="true"
        >
            <path className={styles.gear} fillRule="evenodd" d={GEAR} />
            <circle className={styles.pawl} cx="67" cy="16.2" r="10" />
            <path className={styles.pawl} d={PAWL} />
        </svg>
    );
}
