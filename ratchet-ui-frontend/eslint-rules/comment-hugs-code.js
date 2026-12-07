// @ts-check
/**
 * A comment on its own lines (JSDoc, block or `//`) has no blank line after it: it describes the
 * code that follows. A comment after code on the same line is not checked. The same rule as the
 * backend's Checkstyle `CommentHugsCodeCheck`.
 *
 * @type {import("eslint").Rule.RuleModule}
 */
const rule = {
    meta: {
        type: "layout",
        docs: { description: "No blank line between a comment and the code it describes." },
        messages: { blank: "No blank line between a comment and the code it describes." },
        schema: [],
    },
    create(context) {
        const source = context.sourceCode;
        return {
            Program() {
                for (const comment of source.getAllComments()) {
                    const loc = comment.loc;

                    if (loc === null || loc === undefined) {
                        continue;
                    }

                    const first = source.lines[loc.start.line - 1] ?? "";
                    const ownLine = first.slice(0, loc.start.column).trim() === "";
                    // lines is zero-based, so this is the line after the comment's last.
                    const after = source.lines[loc.end.line];

                    if (ownLine && after !== undefined && after.trim() === "") {
                        context.report({ loc, messageId: "blank" });
                    }
                }
            },
        };
    },
};

export default rule;
