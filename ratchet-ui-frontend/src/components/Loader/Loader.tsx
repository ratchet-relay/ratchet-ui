import onDark from "../../assets/brand/loading-on-dark.svg";
import onLight from "../../assets/brand/loading-on-light.svg";
import stillOnDark from "../../assets/brand/loading-still-on-dark.svg";
import stillOnLight from "../../assets/brand/loading-still-on-light.svg";
import { useShownTheme } from "../../theme/useShownTheme";
import { Spinner } from "../Spinner/Spinner";
import styles from "./Loader.module.css";
import { LOADER_DELAY_MS, useShownAfter } from "./useShownAfter";

/**
 * The whole page waits (the app starting, a page with nothing to show yet): the owner's animated
 * mark, large, over the page's own color, a little see-through. After 300 ms; for reduced motion,
 * the same mark still.
 */
export function PageLoader() {
    const shown = useShownAfter(LOADER_DELAY_MS);
    const dark = useShownTheme() === "dark";

    if (!shown) {
        return null;
    }

    return (
        <div className={styles.page} role="status">
            <picture>
                <source
                    media="(prefers-reduced-motion: reduce)"
                    srcSet={dark ? stillOnDark : stillOnLight}
                />
                <img className={styles.mark} src={dark ? onDark : onLight} alt="" />
            </picture>
            <span className={styles.hidden}>Loading</span>
        </div>
    );
}

interface SectionLoaderProps {
    /** What loads, for screen readers ("Loading topics"). */
    label?: string;
}

/** A part of a shown page waits (a table, a panel): the turning gear where it goes. After 300 ms. */
export function SectionLoader({ label = "Loading" }: SectionLoaderProps) {
    const shown = useShownAfter(LOADER_DELAY_MS);

    if (!shown) {
        return null;
    }

    return (
        <div className={styles.section} role="status">
            <Spinner size="section" />
            <span className={styles.hidden}>{label}</span>
        </div>
    );
}
