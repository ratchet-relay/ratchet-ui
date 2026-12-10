import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { ComponentProps } from "react";
import { describe, expect, it, vi } from "vitest";
import { UnlockDialog } from "./UnlockDialog";

type Props = ComponentProps<typeof UnlockDialog>;

function show(props: Partial<Props> = {}) {
    const all: Props = {
        open: true,
        onCancel: () => undefined,
        waiting: true,
        cluster: "prod-eu",
        passkey: true,
        passphrase: true,
        onPasskey: () => undefined,
        onPassphrase: () => undefined,
        ...props,
    };
    render(<UnlockDialog {...all} />);
    return userEvent.setup();
}

describe("UnlockDialog", () => {
    it("offers both methods with or between them, focus on the passkey", () => {
        show();

        expect(
            screen.getByRole("dialog", { name: "Unlock your session" }),
        ).toHaveAccessibleDescription(/keep working on prod-eu; the request that was waiting runs/);
        expect(screen.getByRole("button", { name: "Unlock with a passkey" })).toHaveFocus();
        expect(screen.getByText("or")).toBeInTheDocument();
        expect(screen.getByLabelText("Passphrase")).toBeVisible();
    });

    it("offers only the passkey when the user has no passphrase", () => {
        show({ passphrase: false });

        expect(screen.getByRole("button", { name: "Unlock with a passkey" })).toBeVisible();
        expect(screen.queryByText("or")).toBeNull();
        expect(screen.queryByLabelText("Passphrase")).toBeNull();
        expect(screen.queryByRole("button", { name: "Unlock with passphrase" })).toBeNull();
    });

    it("offers only the passphrase without a passkey, focus on the field", () => {
        show({ passkey: false });

        expect(screen.queryByRole("button", { name: "Unlock with a passkey" })).toBeNull();
        expect(screen.queryByText("or")).toBeNull();
        expect(screen.getByLabelText("Passphrase")).toHaveFocus();
    });

    it("hands over the passkey and the passphrase", async () => {
        const onPasskey = vi.fn();
        const onPassphrase = vi.fn();
        const user = show({ onPasskey, onPassphrase });

        await user.click(screen.getByRole("button", { name: "Unlock with a passkey" }));
        await user.type(screen.getByLabelText("Passphrase"), "correct horse{Enter}");
        await user.click(screen.getByRole("button", { name: "Unlock with passphrase" }));

        expect(onPasskey).toHaveBeenCalledOnce();
        expect(onPassphrase).toHaveBeenNthCalledWith(1, "correct horse");
        expect(onPassphrase).toHaveBeenCalledTimes(2);
    });

    it("shows the method that runs as busy and holds the other", () => {
        show({ busy: "passkey" });

        expect(screen.getByRole("button", { name: "Unlock with a passkey" })).toHaveAttribute(
            "aria-busy",
            "true",
        );
        expect(screen.getByRole("button", { name: "Unlock with passphrase" })).toBeDisabled();
    });

    it("tells why the passkey failed, and the passphrase that is wrong", () => {
        show({ passkeyProblem: "untrustedCertificate", wrongPassphrase: true });

        expect(screen.getByRole("alert")).toHaveTextContent(
            "Passkeys cannot work hereThis browser does not trust this site's certificate, so passkeys cannot work here. Use your passphrase.",
        );
        expect(screen.getByLabelText("Passphrase")).toHaveAccessibleDescription(
            "That passphrase does not unlock your keys.",
        );
    });

    it("tells a refused passkey without naming a passphrase the user does not have", () => {
        show({ passphrase: false, passkeyProblem: "refused" });

        expect(screen.getByRole("alert")).toHaveTextContent("The browser refused the passkey");
        expect(screen.getByRole("alert")).not.toHaveTextContent("passphrase");
    });

    it("tells another failure in a notice", () => {
        show({ failure: { title: "Too many tries", detail: "Wait a few minutes." } });

        expect(screen.getByRole("alert")).toHaveTextContent("Too many triesWait a few minutes.");
    });

    it("says nothing of a waiting request when none waits", () => {
        show({ waiting: false });

        expect(screen.getByRole("dialog")).toHaveAccessibleDescription(
            "Your keys are locked. Unlock to use your clusters.",
        );
    });

    it("cancels by Cancel, the close button or Escape", async () => {
        const onCancel = vi.fn();
        const user = show({ onCancel });

        await user.click(screen.getByRole("button", { name: "Cancel" }));
        await user.click(screen.getByRole("button", { name: "Close" }));
        await user.keyboard("{Escape}");

        expect(onCancel).toHaveBeenCalledTimes(3);
    });
});
