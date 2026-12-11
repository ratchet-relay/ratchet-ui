import { ChevronDown, ChevronsUpDown, ChevronUp } from "lucide-react";
import { useId, useMemo, useState, type KeyboardEvent, type ReactNode } from "react";
import { Button } from "../Button/Button";
import { describeFailure } from "../ErrorState/failure";
import styles from "./Table.module.css";

export interface Column<T> {
    /** Its id, unique in the table: what a {@link Sort} names. */
    key: string;
    header: string;
    cell: (row: T) => ReactNode;
    /** The value a whole-list table sorts this column by; without it the column does not sort. */
    sortValue?: (row: T) => string | number;
    /** Right-aligned, in figures of one width. */
    numeric?: boolean;
}

export type SortDirection = "ascending" | "descending";

export interface Sort {
    /** The column's key. */
    column: string;
    direction: SortDirection;
}

/**
 * A list one row of which is chosen at a time, its details shown apart (a list over a detail
 * panel): a click anywhere on a row chooses it, and so does its radio button, which arrows move.
 */
export interface Selection<T> {
    /** The chosen row's key; null when none is. */
    selected: string | null;
    onSelect: (row: T) => void;
    /** What a row is, for its radio button's name: "Select 10.0.4.13:7480". */
    label: (row: T) => string;
}

/** A paged table's state, as a query of pages has it. */
export interface More {
    /** Another page exists. */
    hasMore: boolean;
    /** The next page loads. */
    loading: boolean;
    /** What the last Load more threw; null when it did not fail. */
    error: unknown;
    onLoadMore: () => void;
}

interface CommonProps<T> {
    /** The heading over the table, which also names it. */
    title: string;
    /** A line under the title. */
    description?: ReactNode;
    /** Buttons at the right of the heading (Add record). */
    actions?: ReactNode;
    /** A row under the heading, over the rows: filters. */
    toolbar?: ReactNode;
    columns: readonly Column<T>[];
    rows: readonly T[];
    rowKey: (row: T) => string;
    /** A row's actions, usually a `RowMenu`, in a last column with no heading. */
    rowMenu?: (row: T) => ReactNode;
    /**
     * What a click on a row does, usually open its page: for a table whose rows have that one
     * action, in place of a menu and of links in the cells. Enter does it too on a focused row.
     */
    onRowClick?: (row: T) => void;
    /** One row chosen at a time, for a detail panel; not with {@link onRowClick}. */
    select?: Selection<T>;
    /** One quiet line across the table when it has no rows, such as why it is empty. */
    empty?: ReactNode;
}

interface WholeListProps<T> extends CommonProps<T> {
    /** The order shown first, on a column with a `sortValue`; a click on a heading changes it. */
    sort?: Sort;
    /**
     * Rows a page; with more rows than this, a footer steps through the pages. The sort orders the
     * whole list, and a new sort starts again at the first page. Without it, every row shows.
     */
    pageSize?: number;
    more?: undefined;
}

interface PagedProps<T> extends CommonProps<T> {
    /** The rows so far, in the server's order: a footer loads more, and nothing sorts. */
    more: More;
    sort?: undefined;
    pageSize?: undefined;
}

export type TableProps<T> = WholeListProps<T> | PagedProps<T>;

/** Compares text as people read it: "node-2" before "node-10", case aside. */
const TEXT = new Intl.Collator(undefined, { numeric: true, sensitivity: "base" });

/**
 * A table in a card, under its heading. A whole list sorts in the browser by its headings, and with
 * a page size shows one page at a time; a list the server pages keeps the server's order and ends
 * in a footer that loads more. Rows show hover; a row's actions sit in a menu at its end.
 */
export function Table<T>(props: TableProps<T>) {
    const { title, description, actions, toolbar, columns, rows, rowKey, rowMenu, empty, more } =
        props;
    const titleId = useId();
    const radios = useId();
    const { select } = props;
    const onRowClick = props.onRowClick ?? select?.onSelect;
    const [sort, setSort] = useState<Sort | undefined>(props.sort);
    const [page, setPage] = useState(0);
    const sortable = more === undefined;
    const ordered = useMemo(
        () => sorted(rows, columns, sortable ? sort : undefined),
        [rows, columns, sortable, sort],
    );
    const size = props.pageSize ?? Math.max(rows.length, 1);
    // A list that shrank keeps its last page in view.
    const at = Math.min(page, Math.max(Math.ceil(rows.length / size) - 1, 0));
    const shown = ordered.slice(at * size, (at + 1) * size);
    const choose = (column: string) => {
        setSort(next(sort, column));
        setPage(0);
    };
    return (
        <section className={styles.card} aria-labelledby={titleId}>
            <div className={styles.head}>
                <div className={styles.heading}>
                    <h2 className={styles.title} id={titleId}>
                        {title}
                    </h2>
                    {description !== undefined && (
                        <p className={styles.description}>{description}</p>
                    )}
                </div>
                {actions !== undefined && <div className={styles.actions}>{actions}</div>}
            </div>
            {toolbar !== undefined && <div className={styles.toolbar}>{toolbar}</div>}
            <div className={styles.scroll}>
                <table className={styles.table} aria-labelledby={titleId}>
                    <thead>
                        <tr>
                            {select !== undefined && (
                                <th scope="col" className={styles.choose}>
                                    <span className={styles.hidden}>Selected</span>
                                </th>
                            )}
                            {columns.map((column) => (
                                <Heading
                                    key={column.key}
                                    column={column}
                                    sortable={sortable}
                                    sort={sort}
                                    onSort={choose}
                                />
                            ))}
                            {rowMenu !== undefined && (
                                <th scope="col" className={styles.menu}>
                                    <span className={styles.hidden}>Actions</span>
                                </th>
                            )}
                        </tr>
                    </thead>
                    <tbody>
                        {shown.map((row) => (
                            <tr
                                key={rowKey(row)}
                                {...clickable(row, onRowClick, select === undefined)}
                                {...chosen(row, rowKey, select)}
                            >
                                {select !== undefined && (
                                    <td className={styles.choose}>
                                        <input
                                            type="radio"
                                            name={radios}
                                            aria-label={`Select ${select.label(row)}`}
                                            checked={select.selected === rowKey(row)}
                                            onChange={() => {
                                                select.onSelect(row);
                                            }}
                                        />
                                    </td>
                                )}
                                {columns.map((column) => (
                                    <td
                                        key={column.key}
                                        className={column.numeric === true ? styles.numeric : ""}
                                    >
                                        {column.cell(row)}
                                    </td>
                                ))}
                                {rowMenu !== undefined && (
                                    <td className={styles.menu}>{rowMenu(row)}</td>
                                )}
                            </tr>
                        ))}
                        {rows.length === 0 && empty !== undefined && (
                            <tr>
                                <td
                                    className={styles.empty}
                                    colSpan={
                                        columns.length +
                                        (rowMenu === undefined ? 0 : 1) +
                                        (select === undefined ? 0 : 1)
                                    }
                                >
                                    {empty}
                                </td>
                            </tr>
                        )}
                    </tbody>
                </table>
            </div>
            {more !== undefined && <Footer count={rows.length} more={more} />}
            {rows.length > size && (
                <Pager page={at} size={size} count={rows.length} onPage={setPage} />
            )}
        </section>
    );
}

interface HeadingProps<T> {
    column: Column<T>;
    sortable: boolean;
    sort: Sort | undefined;
    onSort: (column: string) => void;
}

/** A column's heading: a button that sorts when the column sorts, its order told by a chevron. */
function Heading<T>({ column, sortable, sort, onSort }: HeadingProps<T>) {
    const className = column.numeric === true ? styles.numeric : "";

    if (!sortable || column.sortValue === undefined) {
        return (
            <th scope="col" className={className}>
                {column.header}
            </th>
        );
    }

    const direction = sort?.column === column.key ? sort.direction : undefined;
    return (
        <th scope="col" className={className} aria-sort={direction}>
            <button
                type="button"
                className={styles.sort}
                onClick={() => {
                    onSort(column.key);
                }}
            >
                {column.header}
                <SortIcon direction={direction} />
            </button>
        </th>
    );
}

/** Up for ascending, down for descending; on other columns a hint shown on hover and focus. */
function SortIcon({ direction }: { direction: SortDirection | undefined }) {
    if (direction === "ascending") {
        return <ChevronUp className={styles.sortIcon} aria-hidden="true" />;
    }

    if (direction === "descending") {
        return <ChevronDown className={styles.sortIcon} aria-hidden="true" />;
    }

    return <ChevronsUpDown className={`${styles.sortIcon} ${styles.hint}`} aria-hidden="true" />;
}

/** A paged table's last line: how many rows are shown, and Load more while there are more. */
function Footer({ count, more }: { count: number; more: More }) {
    const failed = more.error !== null && more.error !== undefined && !more.loading;
    const shown = count.toLocaleString("en-US");
    return (
        <div className={styles.foot}>
            <span className={failed ? styles.failed : ""} role="status">
                {failed && `Couldn't load more: ${describeFailure(more.error).title}`}
                {!failed && (more.hasMore ? `${shown} shown` : `All ${shown} shown`)}
            </span>
            {(more.hasMore || failed) && (
                <Button small busy={more.loading} onClick={more.onLoadMore}>
                    {failed ? "Try again" : "Load more"}
                </Button>
            )}
        </div>
    );
}

interface PagerProps {
    /** The page shown, from 0. */
    page: number;
    size: number;
    count: number;
    onPage: (page: number) => void;
}

/** A whole list's last line, past one page: which rows show, and Previous and Next. */
function Pager({ page, size, count, onPage }: PagerProps) {
    const first = page * size + 1;
    const last = Math.min((page + 1) * size, count);
    const of = (n: number) => n.toLocaleString("en-US");
    return (
        <div className={styles.foot}>
            <span role="status">
                {of(first)}–{of(last)} of {of(count)}
            </span>
            <span className={styles.pages}>
                <Button
                    small
                    disabled={page === 0}
                    onClick={() => {
                        onPage(page - 1);
                    }}
                >
                    Previous
                </Button>
                <Button
                    small
                    disabled={last === count}
                    onClick={() => {
                        onPage(page + 1);
                    }}
                >
                    Next
                </Button>
            </span>
        </div>
    );
}

/**
 * A row's click, Enter and look, when the rows open on a click; nothing otherwise. A chosen row
 * takes no focus itself: its radio button does.
 */
function clickable<T>(row: T, onClick: ((row: T) => void) | undefined, focusable: boolean) {
    if (onClick === undefined) {
        return {};
    }

    return {
        className: styles.clickable,
        tabIndex: focusable ? 0 : undefined,
        onClick: () => {
            onClick(row);
        },
        onKeyDown: (event: KeyboardEvent<HTMLTableRowElement>) => {
            if (event.key === "Enter") {
                onClick(row);
            }
        },
    };
}

/** The chosen row's mark, for its look and for screen readers. */
function chosen<T>(row: T, rowKey: (row: T) => string, select: Selection<T> | undefined) {
    if (select === undefined) {
        return {};
    }

    return { "aria-selected": select.selected === rowKey(row) };
}

/** The sort after a click on a column: the same column flips, another starts ascending. */
function next(sort: Sort | undefined, column: string): Sort {
    if (sort?.column === column) {
        return {
            column,
            direction: sort.direction === "ascending" ? "descending" : "ascending",
        };
    }

    return { column, direction: "ascending" };
}

/** The rows in the sort's order; ties keep the server's order (the sort is stable). */
function sorted<T>(rows: readonly T[], columns: readonly Column<T>[], sort: Sort | undefined) {
    const value = columns.find((column) => column.key === sort?.column)?.sortValue;

    if (sort === undefined || value === undefined) {
        return rows;
    }

    const sign = sort.direction === "ascending" ? 1 : -1;
    return [...rows].sort((a, b) => sign * compare(value(a), value(b)));
}

function compare(a: string | number, b: string | number) {
    if (typeof a === "number" && typeof b === "number") {
        return a - b;
    }

    return TEXT.compare(String(a), String(b));
}
