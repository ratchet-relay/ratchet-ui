// @ts-check
import js from "@eslint/js";
import stylistic from "@stylistic/eslint-plugin";
import jsxA11y from "eslint-plugin-jsx-a11y";
import reactHooks from "eslint-plugin-react-hooks";
import { defineConfig, globalIgnores } from "eslint/config";
import globals from "globals";
import tseslint from "typescript-eslint";
import commentHugsCode from "./eslint-rules/comment-hugs-code.js";

/** The structures that have a blank line before and after them, unless they start or end a block. */
const CONTROL = ["if", "for", "while", "do", "switch", "try"];

// Lint rules only: Prettier owns the layout. The two blank-line rules are the backend's Checkstyle
// rules (CLAUDE.md "Code rules").
export default defineConfig([
    globalIgnores(["target/", "src/api/schema.gen.d.ts"]),
    js.configs.recommended,
    tseslint.configs.strictTypeChecked,
    tseslint.configs.stylisticTypeChecked,
    reactHooks.configs.flat.recommended,
    jsxA11y.flatConfigs.recommended,
    {
        languageOptions: {
            globals: { ...globals.browser },
            parserOptions: { projectService: true, tsconfigRootDir: import.meta.dirname },
        },
        plugins: {
            "@stylistic": stylistic,
            local: { rules: { "comment-hugs-code": commentHugsCode } },
        },
        rules: {
            "@stylistic/padding-line-between-statements": [
                "error",
                { blankLine: "always", prev: "*", next: CONTROL },
                { blankLine: "always", prev: CONTROL, next: "*" },
            ],
            "local/comment-hugs-code": "error",
            "@typescript-eslint/restrict-template-expressions": ["error", { allowNumber: true }],
        },
    },
    {
        // The tool files in plain JavaScript: Node globals, no type information.
        files: ["**/*.js"],
        extends: [tseslint.configs.disableTypeChecked],
        languageOptions: { globals: { ...globals.node } },
    },
]);
