import { Check, ChevronDown } from "lucide-react";
import { DropdownMenu } from "radix-ui";
import { useNavigate } from "react-router";
import type { Session } from "../session/boot";
import { askUnlock, hasMethod, useLockState } from "../session/lock";
import { useLockSession } from "../session/useLockSession";
import { useSignOut } from "../session/useSignOut";
import { chooseTheme, type ThemeChoice, useThemeChoice } from "../theme/themeChoice";
import menu from "../components/Menu/Menu.module.css";
import styles from "./UserMenu.module.css";

interface UserMenuProps {
    session: Session;
    /** No cluster exists yet. */
    firstCluster: boolean;
}

const THEMES: readonly { value: ThemeChoice; label: string; note?: string }[] = [
    { value: "system", label: "System", note: "Follows your computer" },
    { value: "light", label: "Light" },
    { value: "dark", label: "Dark" },
];

/** The user's menu at the end of the top bar: the account, locking, the theme, sign-out. */
export function UserMenu({ session, firstCluster }: UserMenuProps) {
    const navigate = useNavigate();
    const theme = useThemeChoice();
    const { signOut, failed } = useSignOut();
    const { locked, methods } = useLockState();
    const { lock } = useLockSession();

    return (
        <>
            {failed && (
                <p className={styles.error} role="alert">
                    Sign-out failed. Try again.
                </p>
            )}
            <DropdownMenu.Root>
                <DropdownMenu.Trigger className={styles.trigger}>
                    <span className={styles.avatar} aria-hidden="true">
                        {initials(session)}
                    </span>
                    <span>
                        <span className={styles.name}>{session.name}</span>
                        <span className={styles.role}>{role(session, firstCluster)}</span>
                    </span>
                    <ChevronDown className={styles.chevron} aria-hidden="true" />
                </DropdownMenu.Trigger>
                <DropdownMenu.Portal>
                    <DropdownMenu.Content className={menu.content} align="end" sideOffset={4}>
                        <DropdownMenu.Label className={menu.label}>
                            {session.email ?? session.name}
                        </DropdownMenu.Label>
                        <DropdownMenu.Item
                            className={menu.item}
                            onSelect={() => {
                                void navigate("/account");
                            }}
                        >
                            Account
                        </DropdownMenu.Item>
                        {hasMethod(methods) && (
                            <DropdownMenu.Item
                                className={menu.item}
                                onSelect={() => {
                                    if (locked) {
                                        void askUnlock();
                                    } else {
                                        lock();
                                    }
                                }}
                            >
                                <span>
                                    {locked ? "Unlock session" : "Lock session"}
                                    <span className={menu.note}>
                                        {locked
                                            ? "Your clusters wait until you do"
                                            : "Locks your keys; signing in stays"}
                                    </span>
                                </span>
                            </DropdownMenu.Item>
                        )}
                        <DropdownMenu.Separator className={menu.separator} />
                        <DropdownMenu.Label className={menu.label}>Theme</DropdownMenu.Label>
                        <DropdownMenu.RadioGroup
                            value={theme}
                            onValueChange={(value) => {
                                chooseTheme(value as ThemeChoice);
                            }}
                        >
                            {THEMES.map((t) => (
                                <DropdownMenu.RadioItem
                                    key={t.value}
                                    className={menu.item}
                                    value={t.value}
                                >
                                    <span>
                                        {t.label}
                                        {t.note !== undefined && (
                                            <span className={menu.note}>{t.note}</span>
                                        )}
                                    </span>
                                    <DropdownMenu.ItemIndicator className={menu.check}>
                                        <Check aria-hidden="true" />
                                    </DropdownMenu.ItemIndicator>
                                </DropdownMenu.RadioItem>
                            ))}
                        </DropdownMenu.RadioGroup>
                        <DropdownMenu.Separator className={menu.separator} />
                        <DropdownMenu.Item
                            className={menu.item}
                            onSelect={() => {
                                void signOut();
                            }}
                        >
                            Sign out
                        </DropdownMenu.Item>
                    </DropdownMenu.Content>
                </DropdownMenu.Portal>
            </DropdownMenu.Root>
        </>
    );
}

/** Up to two letters from the name's first words, else the address's first. */
export function initials(session: Session): string {
    const words = session.name
        .trim()
        .split(/\s+/)
        .filter((w) => w !== "");
    const letters = words
        .slice(0, 2)
        .map((w) => Array.from(w)[0] ?? "")
        .join("");
    return (letters === "" ? (session.email ?? "?").slice(0, 1) : letters).toUpperCase();
}

/** What the user is here: a UI admin, the account that adds the first cluster, or a member. */
export function role(session: Session, firstCluster: boolean): string {
    if (session.admin) {
        return "UI admin";
    }

    return firstCluster && session.canAddCluster ? "First account" : "Member";
}
