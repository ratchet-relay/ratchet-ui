import { Tooltip as Radix } from "radix-ui";
import { useState, type ReactElement, type ReactNode } from "react";
import styles from "./Tooltip.module.css";

/** How long a pointer rests on the trigger before the tooltip shows. */
const DELAY_MS = 400;

interface TooltipProps {
    /** A few words about the trigger; never the only place something important is said. */
    content: ReactNode;
    /** The trigger: one element that takes a ref, such as a button. */
    children: ReactElement;
    /** Shows it from code (a result to tell, such as "Copied"); hover and focus show it otherwise. */
    open?: boolean;
    side?: "top" | "right" | "bottom" | "left";
}

/** A short label beside a control, shown on hover and keyboard focus (Radix). */
export function Tooltip({ content, children, open, side = "top" }: TooltipProps) {
    const [shown, setShown] = useState(false);
    return (
        <Radix.Provider delayDuration={DELAY_MS}>
            <Radix.Root open={open ?? shown} onOpenChange={setShown}>
                <Radix.Trigger asChild>{children}</Radix.Trigger>
                <Radix.Portal>
                    <Radix.Content
                        className={styles.tooltip}
                        side={side}
                        sideOffset={4}
                        collisionPadding={8}
                    >
                        {content}
                    </Radix.Content>
                </Radix.Portal>
            </Radix.Root>
        </Radix.Provider>
    );
}
