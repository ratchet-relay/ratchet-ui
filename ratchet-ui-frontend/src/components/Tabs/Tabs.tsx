import { Tabs as Radix } from "radix-ui";
import type { ReactNode } from "react";
import styles from "./Tabs.module.css";

export interface Tab {
    /** Its id: what `value` names. */
    value: string;
    label: string;
    /** The panel shown while the tab is chosen. */
    content: ReactNode;
}

interface TabsProps {
    /** What the tabs switch between, for screen readers: "Account". */
    label: string;
    tabs: readonly Tab[];
    /** The chosen tab, when a page keeps it (in the address, for example). */
    value?: string;
    /** The tab chosen first when the page does not keep it; the first tab by default. */
    defaultValue?: string;
    onValueChange?: (value: string) => void;
}

/** Tabs over panels (Radix): arrows move between tabs, a tab shows its panel when chosen. */
export function Tabs({ label, tabs, value, defaultValue, onValueChange }: TabsProps) {
    return (
        <Radix.Root
            className={styles.tabs}
            value={value}
            defaultValue={defaultValue ?? tabs[0]?.value}
            onValueChange={onValueChange}
        >
            <Radix.List className={styles.list} aria-label={label}>
                {tabs.map((tab) => (
                    <Radix.Trigger key={tab.value} className={styles.tab} value={tab.value}>
                        {tab.label}
                    </Radix.Trigger>
                ))}
            </Radix.List>
            {tabs.map((tab) => (
                <Radix.Content key={tab.value} className={styles.panel} value={tab.value}>
                    {tab.content}
                </Radix.Content>
            ))}
        </Radix.Root>
    );
}
