package com.ratchetrelay.ui.build;

import com.puppycrawl.tools.checkstyle.api.DetailAST;

/** Line helpers shared by the checks. Line numbers are 1-based, as Checkstyle gives them. */
final class Lines {

    private Lines() {}

    /**
     * @param ast a node
     * @return the first line of the node and everything under it
     */
    static int first(DetailAST ast) {
        int line = ast.getLineNo();

        for (DetailAST c = ast.getFirstChild(); c != null; c = c.getNextSibling()) {
            line = Math.min(line, first(c));
        }

        return line;
    }

    /**
     * @param ast a node
     * @return the last line of the node and everything under it
     */
    static int last(DetailAST ast) {
        int line = ast.getLineNo();

        for (DetailAST c = ast.getFirstChild(); c != null; c = c.getNextSibling()) {
            line = Math.max(line, last(c));
        }

        return line;
    }

    /**
     * @param text the file's lines, 0-based
     * @param line a line number, 1-based
     * @return whether the line holds only white space
     */
    static boolean blank(String[] text, int line) {
        return line >= 1 && line <= text.length && text[line - 1].isBlank();
    }

    /**
     * @param text the file's lines, 0-based
     * @param after a line number, 1-based
     * @param until a later line number, 1-based
     * @return whether a blank line lies strictly between them
     */
    static boolean blankBetween(String[] text, int after, int until) {
        for (int line = after + 1; line < until; line++) {
            if (blank(text, line)) {
                return true;
            }
        }

        return false;
    }
}
