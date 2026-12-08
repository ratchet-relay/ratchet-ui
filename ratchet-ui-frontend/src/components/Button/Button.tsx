import type { ButtonHTMLAttributes } from "react";
import { Spinner } from "../Spinner/Spinner";
import styles from "./Button.module.css";

export type ButtonVariant = "primary" | "secondary" | "ghost" | "danger";

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
    /** Primary for the step's or page's one action; secondary by default. */
    variant?: ButtonVariant;
    /** Small, for rows and tight places. */
    small?: boolean;
    /** A call runs: a spinner, and the button takes no clicks. */
    busy?: boolean;
}

/** A button. `type` is `button` unless given. */
export function Button({
    variant = "secondary",
    small = false,
    busy = false,
    type = "button",
    disabled,
    className,
    children,
    ...rest
}: ButtonProps) {
    const classes = [styles.button, styles[variant], small ? styles.small : "", className ?? ""];
    return (
        <button
            {...rest}
            type={type}
            className={classes.join(" ").trim()}
            disabled={disabled === true || busy}
            aria-busy={busy || undefined}
        >
            {busy && <Spinner />}
            {children}
        </button>
    );
}
