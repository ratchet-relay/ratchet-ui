import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it } from "vitest";
import { FileDrop, formatBytes } from "./FileDrop";

function pem(text: string, name = "ca.pem") {
    return new File([text], name, { type: "application/x-pem-file" });
}

/** A PEM certificate, at most 64 bytes in this test, refused unless it starts as one. */
function Certificate({ error }: { error?: string }) {
    const [file, setFile] = useState<File | null>(null);
    return (
        <FileDrop
            label="Client CA"
            help="The certificate that signed the users' certificates."
            accept=".pem,.crt"
            maxBytes={64}
            check={async (candidate) =>
                (await candidate.text()).startsWith("-----BEGIN") ? null : "Not a PEM certificate"
            }
            file={file}
            onFileChange={setFile}
            {...(error === undefined ? {} : { error })}
        />
    );
}

describe("FileDrop", () => {
    it("takes a picked file and shows it as one row with Remove", async () => {
        const user = userEvent.setup();
        render(<Certificate />);
        const input = screen.getByLabelText("Client CA");

        expect(input).toHaveAccessibleDescription(
            "The certificate that signed the users' certificates.",
        );
        await user.upload(input, pem("-----BEGIN CERTIFICATE-----"));

        expect(await screen.findByText("ca.pem")).toBeVisible();
        expect(screen.getByText("27 bytes")).toBeVisible();
        expect(screen.queryByText(/Drop a file here/)).toBeNull();
    });

    it("refuses a file too large or not of the kind, and stays open", async () => {
        const user = userEvent.setup();
        render(<Certificate />);
        const input = screen.getByLabelText("Client CA");

        await user.upload(input, pem("-----BEGIN " + "A".repeat(80)));
        expect(await screen.findByText("Larger than 64 bytes")).toBeVisible();
        expect(input).toBeInvalid();

        await user.upload(input, pem("hello"));
        expect(await screen.findByText("Not a PEM certificate")).toBeVisible();
        expect(screen.getByText(/Drop a file here/)).toBeVisible();
        expect(screen.queryByText("ca.pem")).toBeNull();
    });

    it("takes a dropped file, showing the drag over the box", async () => {
        render(<Certificate />);
        const box = screen.getByText(/Drop a file here/).closest("label");

        if (box === null) {
            throw new Error("no box");
        }

        fireEvent.dragEnter(box);
        expect(box.className).toMatch(/over/);
        fireEvent.drop(box, { dataTransfer: { files: [pem("-----BEGIN CERTIFICATE-----")] } });

        expect(await screen.findByText("ca.pem")).toBeVisible();
    });

    it("removes the file and gives the focus back to the field", async () => {
        const user = userEvent.setup();
        render(<Certificate />);
        await user.upload(screen.getByLabelText("Client CA"), pem("-----BEGIN CERTIFICATE-----"));

        await user.click(await screen.findByRole("button", { name: "Remove ca.pem" }));

        expect(screen.getByText(/Drop a file here/)).toBeVisible();
        expect(screen.getByLabelText("Client CA")).toHaveFocus();
    });

    it("shows an error from outside under the file taken", async () => {
        const user = userEvent.setup();
        render(<Certificate error="The server refused this certificate." />);

        await user.upload(screen.getByLabelText("Client CA"), pem("-----BEGIN CERTIFICATE-----"));

        expect(await screen.findByText("ca.pem")).toBeVisible();
        expect(screen.getByLabelText("Client CA")).toHaveAccessibleDescription(
            /The server refused this certificate\./,
        );
    });

    it("writes sizes for people", () => {
        expect(formatBytes(512)).toBe("512 bytes");
        expect(formatBytes(64 * 1024)).toBe("64 KB");
        expect(formatBytes(1536)).toBe("1.5 KB");
        expect(formatBytes(3 * 1024 * 1024)).toBe("3 MB");
    });
});
