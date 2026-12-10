/** A unit a number field offers: its value, its label and how many of the base unit it holds. */
export type Unit = readonly [value: string, label: string, size: number];

const KB = 1024;
const HOUR = 60 * 60 * 1000;

/** Sizes, in bytes. */
export const SIZE_UNITS: readonly Unit[] = [
    ["bytes", "bytes", 1],
    ["KB", "KB", KB],
    ["MB", "MB", KB * KB],
];

/** Times, in milliseconds. */
export const TIME_UNITS: readonly Unit[] = [
    ["minutes", "Minutes", 60 * 1000],
    ["hours", "Hours", HOUR],
    ["days", "Days", 24 * HOUR],
];

/** The units as a select's options. */
export function options(units: readonly Unit[]): (readonly [string, string])[] {
    return units.map(([value, label]) => [value, label] as const);
}

/** An amount as a form shows it: its number in the largest unit that holds it whole. */
export interface Amount {
    amount: string;
    unit: string;
}

/**
 * A value in the largest unit that holds it whole: 1048576 bytes is 1 MB, 1536 is 1536 bytes, 7
 * days of milliseconds is 7 days.
 */
export function split(value: number, units: readonly Unit[]): Amount {
    for (const [unit, , size] of [...units].reverse()) {
        if (value >= size && value % size === 0) {
            return { amount: String(value / size), unit };
        }
    }

    const [first] = units;
    return { amount: String(value), unit: first?.[0] ?? "" };
}

/**
 * The value of an amount in the base unit, or null when it is not a whole number of 1 or more.
 *
 * @param amount as typed
 */
export function join({ amount, unit }: Amount, units: readonly Unit[]): number | null {
    const n = wholeNumber(amount);
    const size = units.find(([value]) => value === unit)?.[2];

    if (n === null || size === undefined) {
        return null;
    }

    const value = n * size;
    return Number.isSafeInteger(value) ? value : null;
}

/** A typed whole number of 1 or more, or null when it is not one. */
export function wholeNumber(text: string): number | null {
    const trimmed = text.trim();

    if (!/^[0-9]+$/.test(trimmed)) {
        return null;
    }

    const n = Number(trimmed);
    return n >= 1 && Number.isSafeInteger(n) ? n : null;
}
