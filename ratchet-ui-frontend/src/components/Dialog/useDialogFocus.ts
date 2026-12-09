import { useRef } from "react";

/**
 * Where focus goes as a dialog opens and closes, for its Radix `Content`. On open: the element
 * marked `data-first-focus` in it, when there is one, else Radix's choice (the first button, or
 * Cancel in a confirm). On close: back to what had focus before, such as the button or menu that
 * opened it. (Radix gives it to the dialog's own `Trigger`, and ours open from code, with none.)
 */
export function useDialogFocus() {
    const opener = useRef<Element | null>(null);
    return {
        onOpenAutoFocus: (event: Event) => {
            opener.current = document.activeElement;
            const dialog = event.target instanceof HTMLElement ? event.target : null;
            const first = dialog?.querySelector<HTMLElement>("[data-first-focus]");

            if (first !== null && first !== undefined) {
                event.preventDefault();
                first.focus();
            }
        },
        onCloseAutoFocus: (event: Event) => {
            event.preventDefault();

            if (opener.current instanceof HTMLElement) {
                opener.current.focus();
            }

            opener.current = null;
        },
    };
}
