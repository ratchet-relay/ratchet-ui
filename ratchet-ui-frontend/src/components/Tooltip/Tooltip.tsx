import { Tooltip as Radix } from "radix-ui";
import { useState, type FocusEvent, type ReactElement, type ReactNode } from "react";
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

/**
 * A short label beside a control, shown on hover and keyboard focus (Radix). Focus from code or a
 * click (a dialog focusing its close button as it opens) does not show it.
 */
export function Tooltip({ content, children, open, side = "top" }: TooltipProps) {
    const [shown, setShown] = useState(false);
    return (
        <Radix.Provider delayDuration={DELAY_MS}>
            <Radix.Root open={open ?? shown} onOpenChange={setShown}>
                <Radix.Trigger asChild onFocus={onlyKeyboardFocus}>
                    {children}
                </Radix.Trigger>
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

/** Keeps Radix from opening the tooltip on a focus the browser shows no focus ring for. */
function onlyKeyboardFocus(event: FocusEvent<HTMLElement>) {
    if (!focusVisible(event.currentTarget)) {
        event.preventDefault();
    }
}

function focusVisible(element: HTMLElement) {
    try {
        return element.matches(":focus-visible");
    } catch {
        // A browser (or test DOM) without :focus-visible: show it on every focus.
        return true;
    }
}
