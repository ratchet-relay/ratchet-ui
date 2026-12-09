import type { ButtonHTMLAttributes } from "react";
import { Link, type LinkProps } from "react-router";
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
    return (
        <button
            {...rest}
            type={type}
            className={buttonClasses(variant, small, className)}
            disabled={disabled === true || busy}
            aria-busy={busy || undefined}
        >
            {busy && <Spinner />}
            {children}
        </button>
    );
}

interface ButtonLinkProps extends LinkProps {
    variant?: ButtonVariant;
    small?: boolean;
}

/** A link inside the app that looks like a button: for an action that opens a page. */
export function ButtonLink({
    variant = "secondary",
    small = false,
    className,
    ...rest
}: ButtonLinkProps) {
    return <Link {...rest} className={buttonClasses(variant, small, className)} />;
}

function buttonClasses(variant: ButtonVariant, small: boolean, className: string | undefined) {
    return [styles.button, styles[variant], small ? styles.small : "", className ?? ""]
        .join(" ")
        .trim();
}
