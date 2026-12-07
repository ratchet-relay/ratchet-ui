import { useQueryClient } from "@tanstack/react-query";
import { DropdownMenu } from "radix-ui";
import { useState } from "react";
import { useNavigate } from "react-router";
import { api, done } from "../api/client";
import type { Session } from "../session/boot";
import { useReboot } from "../session/useBoot";
import styles from "./UserMenu.module.css";

interface UserMenuProps {
    session: Session;
}

/** The user's menu at the foot of the sidebar: the account page and sign-out. */
export function UserMenu({ session }: UserMenuProps) {
    const navigate = useNavigate();
    const queryClient = useQueryClient();
    const reboot = useReboot();
    const [failed, setFailed] = useState(false);

    async function signOut(): Promise<void> {
        try {
            await done(api.POST("/api/session/logout"));
        } catch {
            setFailed(true);
            return;
        }

        queryClient.clear();
        await reboot();
    }

    return (
        <>
            <DropdownMenu.Root>
                <DropdownMenu.Trigger className={styles.trigger}>
                    {session.name}
                </DropdownMenu.Trigger>
                <DropdownMenu.Portal>
                    <DropdownMenu.Content className={styles.content} side="top" align="start">
                        <DropdownMenu.Item
                            className={styles.item}
                            onSelect={() => {
                                void navigate("/account");
                            }}
                        >
                            Account
                        </DropdownMenu.Item>
                        <DropdownMenu.Separator className={styles.separator} />
                        <DropdownMenu.Item
                            className={styles.item}
                            onSelect={() => {
                                void signOut();
                            }}
                        >
                            Sign out
                        </DropdownMenu.Item>
                    </DropdownMenu.Content>
                </DropdownMenu.Portal>
            </DropdownMenu.Root>
            {failed && (
                <p className={styles.error} role="alert">
                    Sign-out failed. Try again.
                </p>
            )}
        </>
    );
}
