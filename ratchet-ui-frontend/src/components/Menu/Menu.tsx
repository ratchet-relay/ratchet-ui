import { Ellipsis } from "lucide-react";
import { DropdownMenu } from "radix-ui";
import { createContext, use, useRef, type ReactElement, type ReactNode } from "react";
import { Link } from "react-router";
import { IconButton } from "../Button/Button";
import styles from "./Menu.module.css";

interface MenuProps {
    /** The button that opens it: one element that takes a ref, such as a `Button`. */
    trigger: ReactElement;
    /** `MenuItem`, `MenuLink`, `MenuLabel` and `MenuSeparator`. */
    children: ReactNode;
    /** The side of the trigger the menu lines up with. */
    align?: "start" | "end";
}

/** Takes a chosen item's action, to run once the menu has closed. */
const Chosen = createContext<(action: () => void) => void>((action) => {
    action();
});

/**
 * A list of actions opened from a button: a page's or a row's (Radix DropdownMenu). A chosen
 * item's action runs once the menu has closed and focus is back on the button, so a dialog it opens
 * returns focus there when it closes. (While the menu is open the button cannot take focus, and a
 * dialog opened at once would find focus nowhere when the menu goes.)
 */
export function Menu({ trigger, children, align = "end" }: MenuProps) {
    const button = useRef<HTMLButtonElement>(null);
    const pending = useRef<(() => void) | null>(null);
    const choose = (action: () => void) => {
        pending.current = action;
    };
    return (
        <DropdownMenu.Root>
            <DropdownMenu.Trigger asChild ref={button}>
                {trigger}
            </DropdownMenu.Trigger>
            <DropdownMenu.Portal>
                <DropdownMenu.Content
                    className={styles.content}
                    align={align}
                    sideOffset={4}
                    collisionPadding={8}
                    onCloseAutoFocus={(event) => {
                        const action = pending.current;
                        pending.current = null;

                        if (action !== null) {
                            event.preventDefault();
                            button.current?.focus();
                            action();
                        }
                    }}
                >
                    <Chosen value={choose}>{children}</Chosen>
                </DropdownMenu.Content>
            </DropdownMenu.Portal>
        </DropdownMenu.Root>
    );
}

interface RowMenuProps {
    /** What the row is, for the button's name: "Actions for prod-eu". */
    name: string;
    children: ReactNode;
}

/** A table row's actions, behind an extra small icon button. */
export function RowMenu({ name, children }: RowMenuProps) {
    const trigger = (
        <IconButton label={`Actions for ${name}`} size="xsmall">
            <Ellipsis aria-hidden="true" />
        </IconButton>
    );
    return <Menu trigger={trigger}>{children}</Menu>;
}

interface MenuItemProps {
    /** Runs when the item is chosen, once the menu has closed. */
    onSelect: () => void;
    /** Destructive: red, and usually last, after a separator. */
    danger?: boolean;
    disabled?: boolean;
    /** A second line in small muted text. */
    note?: string;
    children: ReactNode;
}

/** An action in a menu. */
export function MenuItem({ onSelect, danger = false, disabled, note, children }: MenuItemProps) {
    const chosen = use(Chosen);
    return (
        <DropdownMenu.Item
            className={itemClasses(danger)}
            disabled={disabled}
            onSelect={() => {
                chosen(onSelect);
            }}
        >
            <ItemText note={note}>{children}</ItemText>
        </DropdownMenu.Item>
    );
}

interface MenuLinkProps {
    /** The address inside the app. */
    to: string;
    note?: string;
    children: ReactNode;
}

/** An item that opens a page. */
export function MenuLink({ to, note, children }: MenuLinkProps) {
    return (
        <DropdownMenu.Item className={itemClasses(false)} asChild>
            <Link to={to}>
                <ItemText note={note}>{children}</ItemText>
            </Link>
        </DropdownMenu.Item>
    );
}

/** A heading over a group of items. */
export function MenuLabel({ children }: { children: ReactNode }) {
    return <DropdownMenu.Label className={styles.label}>{children}</DropdownMenu.Label>;
}

/** A line between groups of items. */
export function MenuSeparator() {
    return <DropdownMenu.Separator className={styles.separator} />;
}

function ItemText({ note, children }: { note: string | undefined; children: ReactNode }) {
    if (note === undefined) {
        return children;
    }

    return (
        <span>
            {children}
            <span className={styles.note}>{note}</span>
        </span>
    );
}

function itemClasses(danger: boolean) {
    return danger ? `${styles.item} ${styles.danger}` : styles.item;
}
