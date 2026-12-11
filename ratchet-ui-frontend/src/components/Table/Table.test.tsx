import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { ApiProblem } from "../../api/problem";
import { MenuItem, RowMenu } from "../Menu/Menu";
import { Table, type Column, type More } from "./Table";

interface Node {
    id: string;
    name: string;
    groups: number;
}

/** In the server's order. */
const NODES: readonly Node[] = [
    { id: "a", name: "node-10", groups: 3 },
    { id: "b", name: "node-2", groups: 1 },
    { id: "c", name: "Node-1", groups: 3 },
];

const COLUMNS: readonly Column<Node>[] = [
    { key: "name", header: "Name", cell: (node) => node.name, sortValue: (node) => node.name },
    {
        key: "groups",
        header: "Groups",
        cell: (node) => node.groups,
        sortValue: (node) => node.groups,
        numeric: true,
    },
    { key: "id", header: "Id", cell: (node) => node.id },
];

/** The first cell of each body row. */
function names() {
    const rows = within(screen.getByRole("table")).getAllByRole("row").slice(1);
    return rows.map((row) => within(row).getAllByRole("cell")[0]?.textContent);
}

function more(change: Partial<More> = {}): More {
    return { hasMore: true, loading: false, error: null, onLoadMore: () => undefined, ...change };
}

describe("Table", () => {
    it("names the table by its title and sorts by the page's first sort, naturally", () => {
        render(
            <Table
                title="Nodes"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                sort={{ column: "name", direction: "ascending" }}
            />,
        );

        expect(screen.getByRole("table", { name: "Nodes" })).toBeVisible();
        expect(names()).toEqual(["Node-1", "node-2", "node-10"]);
        expect(screen.getByRole("columnheader", { name: "Name" })).toHaveAttribute(
            "aria-sort",
            "ascending",
        );
        expect(screen.getByRole("columnheader", { name: "Groups" })).not.toHaveAttribute(
            "aria-sort",
        );
        expect(screen.queryByRole("button", { name: "Id" })).toBeNull();
    });

    it("flips the sorted column, and sorts another ascending with ties in the server's order", async () => {
        const user = userEvent.setup();
        render(
            <Table
                title="Nodes"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                sort={{ column: "name", direction: "ascending" }}
            />,
        );

        await user.click(screen.getByRole("button", { name: "Name" }));

        expect(names()).toEqual(["node-10", "node-2", "Node-1"]);
        expect(screen.getByRole("columnheader", { name: "Name" })).toHaveAttribute(
            "aria-sort",
            "descending",
        );

        await user.click(screen.getByRole("button", { name: "Groups" }));

        expect(names()).toEqual(["node-2", "node-10", "Node-1"]);
        expect(screen.getByRole("columnheader", { name: "Groups" })).toHaveAttribute(
            "aria-sort",
            "ascending",
        );
        expect(screen.getByRole("columnheader", { name: "Name" })).not.toHaveAttribute("aria-sort");
    });

    it("puts each row's menu in a last column named Actions", async () => {
        const user = userEvent.setup();
        const disable = vi.fn();
        render(
            <Table
                title="Nodes"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                rowMenu={(node) => (
                    <RowMenu name={node.name}>
                        <MenuItem
                            danger
                            onSelect={() => {
                                disable(node.id);
                            }}
                        >
                            Remove node
                        </MenuItem>
                    </RowMenu>
                )}
            />,
        );

        expect(screen.getByRole("columnheader", { name: "Actions" })).toBeInTheDocument();
        await user.click(screen.getByRole("button", { name: "Actions for node-2" }));
        await user.click(await screen.findByRole("menuitem", { name: "Remove node" }));

        await vi.waitFor(() => {
            expect(disable).toHaveBeenCalledWith("b");
        });
    });

    it("shows a whole list a page at a time, and a new sort starts at the first page", async () => {
        const many: Node[] = Array.from({ length: 12 }, (_, i) => ({
            id: String(i),
            name: `node-${String(i + 1)}`,
            groups: 12 - i,
        }));
        const user = userEvent.setup();
        render(
            <Table
                title="Nodes"
                columns={COLUMNS}
                rows={many}
                rowKey={(node) => node.id}
                sort={{ column: "name", direction: "ascending" }}
                pageSize={5}
            />,
        );

        expect(names()).toEqual(["node-1", "node-2", "node-3", "node-4", "node-5"]);
        expect(screen.getByRole("status")).toHaveTextContent("1–5 of 12");
        expect(screen.getByRole("button", { name: "Previous" })).toBeDisabled();
        await user.click(screen.getByRole("button", { name: "Next" }));
        await user.click(screen.getByRole("button", { name: "Next" }));
        expect(names()).toEqual(["node-11", "node-12"]);
        expect(screen.getByRole("status")).toHaveTextContent("11–12 of 12");
        expect(screen.getByRole("button", { name: "Next" })).toBeDisabled();
        // The sort orders the whole list, from its first page.
        await user.click(screen.getByRole("button", { name: "Groups" }));
        expect(names()).toEqual(["node-12", "node-11", "node-10", "node-9", "node-8"]);
    });

    it("opens a row on a click or Enter, with no menu and no links", async () => {
        const opened: string[] = [];
        const user = userEvent.setup();
        render(
            <Table
                title="Nodes"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                onRowClick={(node) => opened.push(node.id)}
            />,
        );

        await user.click(screen.getByText("node-2"));
        // The clicked row has focus; Tab moves to the next row.
        await user.tab();
        await user.keyboard("{Enter}");
        expect(opened).toEqual(["b", "c"]);
        expect(screen.queryByRole("columnheader", { name: "Actions" })).toBeNull();
    });

    it("chooses one row by a click anywhere on it or by its radio button", async () => {
        const user = userEvent.setup();
        function Chosen() {
            const [selected, setSelected] = useState<string | null>("a");
            return (
                <Table
                    title="Nodes"
                    toolbar={<span>Filters</span>}
                    columns={COLUMNS}
                    rows={NODES}
                    rowKey={(node) => node.id}
                    select={{
                        selected,
                        onSelect: (node) => {
                            setSelected(node.id);
                        },
                        label: (node) => node.name,
                    }}
                />
            );
        }
        render(<Chosen />);

        expect(screen.getByText("Filters")).toBeVisible();
        expect(screen.getByRole("radio", { name: "Select node-10" })).toBeChecked();
        await user.click(screen.getByText("node-2"));
        expect(screen.getByRole("radio", { name: "Select node-2" })).toBeChecked();
        expect(screen.getByText("node-2").closest("tr")).toHaveAttribute("aria-selected", "true");
        expect(screen.getByText("node-10").closest("tr")).toHaveAttribute("aria-selected", "false");
        await user.click(screen.getByRole("radio", { name: "Select Node-1" }));
        expect(screen.getByRole("radio", { name: "Select Node-1" })).toBeChecked();
    });

    it("shows no pager while the rows fit one page", () => {
        render(
            <Table
                title="Nodes"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                pageSize={5}
            />,
        );

        expect(names()).toHaveLength(3);
        expect(screen.queryByRole("button", { name: "Next" })).toBeNull();
    });

    it("keeps a paged table in the server's order, with no sort buttons", () => {
        render(
            <Table
                title="Audit log"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                more={more()}
            />,
        );

        expect(names()).toEqual(["node-10", "node-2", "Node-1"]);
        expect(screen.queryByRole("button", { name: "Name" })).toBeNull();
    });

    it("ends a paged table in how many rows are shown and Load more", async () => {
        const user = userEvent.setup();
        const onLoadMore = vi.fn();
        const { rerender } = render(
            <Table
                title="Audit log"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                more={more({ onLoadMore })}
            />,
        );

        expect(screen.getByRole("status")).toHaveTextContent("3 shown");
        await user.click(screen.getByRole("button", { name: "Load more" }));
        expect(onLoadMore).toHaveBeenCalledOnce();

        rerender(
            <Table
                title="Audit log"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                more={more({ onLoadMore, loading: true })}
            />,
        );

        expect(screen.getByRole("button", { name: "Load more" })).toBeDisabled();

        rerender(
            <Table
                title="Audit log"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                more={more({ hasMore: false })}
            />,
        );

        expect(screen.getByRole("status")).toHaveTextContent("All 3 shown");
        expect(screen.queryByRole("button", { name: "Load more" })).toBeNull();
    });

    it("tells a failed page by its problem's title, keeps the rows, and offers Try again", async () => {
        const user = userEvent.setup();
        const onLoadMore = vi.fn();
        const error = new ApiProblem({
            status: 503,
            title: "The database is unavailable",
            reason: "databaseUnavailable",
        });
        render(
            <Table
                title="Audit log"
                columns={COLUMNS}
                rows={NODES}
                rowKey={(node) => node.id}
                more={more({ error, onLoadMore })}
            />,
        );

        expect(screen.getByRole("status")).toHaveTextContent(
            "Couldn't load more: The database is unavailable",
        );
        expect(names()).toHaveLength(3);
        await user.click(screen.getByRole("button", { name: "Try again" }));
        expect(onLoadMore).toHaveBeenCalledOnce();
    });
});
