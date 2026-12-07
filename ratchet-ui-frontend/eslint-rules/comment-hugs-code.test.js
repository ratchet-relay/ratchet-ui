// @ts-check
import { RuleTester } from "eslint";
import { describe, it } from "vitest";
import rule from "./comment-hugs-code.js";

RuleTester.describe = describe;
RuleTester.it = it;
RuleTester.itOnly = it.only;

const tester = new RuleTester();

tester.run("comment-hugs-code", rule, {
    valid: [
        "// says what follows\nconst a = 1;",
        "/** says what follows */\nfunction f() {}",
        "/*\n * over\n * lines\n */\nconst a = 1;",
        "const a = 1; // after code\n\nconst b = 2;",
        "function f() {\n    g();\n    // last in its block\n}",
        "const a = 1;\n\n// says what follows\nconst b = 2;",
        "// the end of the file",
    ],
    invalid: [
        { code: "// says what follows\n\nconst a = 1;", errors: [{ messageId: "blank" }] },
        { code: "/** says what follows */\n\nfunction f() {}", errors: [{ messageId: "blank" }] },
        { code: "/*\n * over\n * lines\n */\n\nconst a = 1;", errors: [{ messageId: "blank" }] },
        { code: "function f() {\n    // here\n\n    g();\n}", errors: [{ messageId: "blank" }] },
    ],
});
