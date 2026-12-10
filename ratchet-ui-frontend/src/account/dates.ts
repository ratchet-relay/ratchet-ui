const DAY = new Intl.DateTimeFormat("en-US", { month: "short", day: "numeric", year: "numeric" });
const TIME = new Intl.DateTimeFormat("en-US", { hour: "numeric", minute: "2-digit" });

/** A day: "Mar 14, 2026". */
export function day(iso: string): string {
    return DAY.format(new Date(iso));
}

/** A moment: "Today 9:02 AM", else "Mar 14, 2026, 9:02 AM". */
export function moment(iso: string, now: Date = new Date()): string {
    const at = new Date(iso);
    const today = at.toDateString() === now.toDateString();
    return today ? `Today ${TIME.format(at)}` : `${DAY.format(at)}, ${TIME.format(at)}`;
}
