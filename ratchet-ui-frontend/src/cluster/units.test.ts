import { describe, expect, it } from "vitest";
import { join, SIZE_UNITS, split, TIME_UNITS } from "./units";

describe("units", () => {
    it("shows a value in the largest unit that holds it whole", () => {
        expect(split(1024 * 1024, SIZE_UNITS)).toEqual({ amount: "1", unit: "MB" });
        expect(split(1536, SIZE_UNITS)).toEqual({ amount: "1536", unit: "bytes" });
        expect(split(640 * 1024, SIZE_UNITS)).toEqual({ amount: "640", unit: "KB" });
        expect(split(7 * 24 * 3600 * 1000, TIME_UNITS)).toEqual({ amount: "7", unit: "days" });
        expect(split(36 * 3600 * 1000, TIME_UNITS)).toEqual({ amount: "36", unit: "hours" });
    });

    it("reads an amount back, refusing what is not a whole number of 1 or more", () => {
        expect(join({ amount: " 4 ", unit: "MB" }, SIZE_UNITS)).toBe(4 * 1024 * 1024);
        expect(join({ amount: "3", unit: "days" }, TIME_UNITS)).toBe(3 * 24 * 3600 * 1000);
        expect(join({ amount: "0", unit: "MB" }, SIZE_UNITS)).toBeNull();
        expect(join({ amount: "1.5", unit: "MB" }, SIZE_UNITS)).toBeNull();
        expect(join({ amount: "", unit: "MB" }, SIZE_UNITS)).toBeNull();
        expect(join({ amount: "2", unit: "weeks" }, TIME_UNITS)).toBeNull();
    });
});
