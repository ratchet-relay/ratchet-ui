import fullOnDark from "../../assets/brand/full-on-dark.svg";
import fullOnLight from "../../assets/brand/full-on-light.svg";
import smallOnDark from "../../assets/brand/small-on-dark.svg";
import smallOnLight from "../../assets/brand/small-on-light.svg";
import { useShownTheme } from "../../theme/useShownTheme";
import styles from "./ProductMark.module.css";

/** Where the mark sits: the shell (small mark), the setup card, or above a bare page. */
export type MarkPlace = "shell" | "wizard" | "bare";

interface ProductMarkProps {
    place: MarkPlace;
}

/**
 * The owner's icon and the product's name on one line, the icon as tall as the name. The full mark
 * above 32 px, the small one at 32 px and under; the file for the theme the page shows.
 */
export function ProductMark({ place }: ProductMarkProps) {
    const dark = useShownTheme() === "dark";
    const small = place === "shell";
    const src = small ? (dark ? smallOnDark : smallOnLight) : dark ? fullOnDark : fullOnLight;
    return (
        <p className={`${styles.mark} ${styles[place]}`}>
            <img className={styles.icon} src={src} alt="" />
            Ratchet UI
        </p>
    );
}
