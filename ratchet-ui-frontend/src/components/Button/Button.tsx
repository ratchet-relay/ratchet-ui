import type { ButtonHTMLAttributes, ReactElement, ReactNode } from "react";
import { Link, type LinkProps } from "react-router";
import { Spinner } from "../Spinner/Spinner";
import { Tooltip } from "../Tooltip/Tooltip";
import styles from "./Button.module.css";

/**
 * Primary for the step's or page's one action; secondary by default. Danger fills red, for the
 * last step of a destructive action (a confirm); danger outline is red only in its text until
 * hovered, for a destructive action on a page (the danger zone's rows).
 */
export type ButtonVariant = "primary" | "secondary" | "ghost" | "danger" | "dangerOutline";

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
    variant?: ButtonVariant;
    /** Small, for rows and tight places. */
    small?: boolean;
    /** As wide as its container: the single action of a narrow form (Sign in, Unlock). */
    block?: boolean;
    /** A call runs: a spinner, and the button takes no clicks. */
    busy?: boolean;
}

/** A button. `type` is `button` unless given. */
export function Button({
    variant = "secondary",
    small = false,
    block = false,
    busy = false,
    type = "button",
    disabled,
    className,
    children,
    ...rest
}: ButtonProps) {
    const size = small ? "small" : "medium";
    return (
        <button
            {...rest}
            type={type}
            className={buttonClasses(variant, size, block, className)}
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
    block?: boolean;
}

/** A link inside the app that looks like a button: for an action that opens a page. */
export function ButtonLink({
    variant = "secondary",
    small = false,
    block = false,
    className,
    ...rest
}: ButtonLinkProps) {
    const size = small ? "small" : "medium";
    return <Link {...rest} className={buttonClasses(variant, size, block, className)} />;
}

/** Medium is a control's height; small fits a row; extra small fits a line of text or a table cell. */
export type IconButtonSize = "medium" | "small" | "xsmall";

interface IconButtonProps extends Omit<
    ButtonHTMLAttributes<HTMLButtonElement>,
    "children" | "aria-label"
> {
    /** What it does, in a few words: its accessible name, and its tooltip unless one is given. */
    label: string;
    /** The icon, `aria-hidden`. */
    children: ReactElement;
    variant?: ButtonVariant;
    size?: IconButtonSize;
    /** The tooltip in place of the label: a result to tell, such as "Copied". */
    tooltip?: ReactNode;
    /** Shows the tooltip from code; hover and keyboard focus show it otherwise. */
    tooltipOpen?: boolean;
}

/**
 * A square button showing only an icon (a row's menu, a copy, a close). The label names it for
 * screen readers and shows in a tooltip on hover and keyboard focus. Ghost by default.
 */
export function IconButton({
    label,
    variant = "ghost",
    size = "medium",
    tooltip,
    tooltipOpen,
    type = "button",
    className,
    children,
    ...rest
}: IconButtonProps) {
    const classes = [buttonClasses(variant, size, false, className), styles.icon].join(" ");
    return (
        <Tooltip content={tooltip ?? label} open={tooltipOpen}>
            <button {...rest} type={type} className={classes} aria-label={label}>
                {children}
            </button>
        </Tooltip>
    );
}

function buttonClasses(
    variant: ButtonVariant,
    size: IconButtonSize,
    block: boolean,
    className: string | undefined,
) {
    return [
        styles.button,
        styles[variant],
        styles[size],
        block ? styles.block : "",
        className ?? "",
    ]
        .join(" ")
        .replace(/\s+/g, " ")
        .trim();
}
