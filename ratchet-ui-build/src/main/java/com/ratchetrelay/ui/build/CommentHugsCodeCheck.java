package com.ratchetrelay.ui.build;

import com.puppycrawl.tools.checkstyle.api.AbstractCheck;
import com.puppycrawl.tools.checkstyle.api.DetailAST;
import com.puppycrawl.tools.checkstyle.api.TokenTypes;

/**
 * A comment on its own lines (Javadoc, block or {@code //}) has no blank line after it: it
 * describes the code that follows. A comment after code on the same line is not checked.
 */
public final class CommentHugsCodeCheck extends AbstractCheck {

    private static final int[] TOKENS = {
        TokenTypes.SINGLE_LINE_COMMENT, TokenTypes.BLOCK_COMMENT_BEGIN
    };

    @Override
    public boolean isCommentNodesRequired() {
        return true;
    }

    @Override
    public int[] getDefaultTokens() {
        return TOKENS.clone();
    }

    @Override
    public int[] getAcceptableTokens() {
        return TOKENS.clone();
    }

    @Override
    public int[] getRequiredTokens() {
        return TOKENS.clone();
    }

    @Override
    public void visitToken(DetailAST ast) {
        String[] text = getLines();
        String line = text[ast.getLineNo() - 1];

        if (!line.substring(0, Math.min(ast.getColumnNo(), line.length())).isBlank()) {
            return;
        }

        int end = ast.getLineNo();

        if (ast.getType() == TokenTypes.BLOCK_COMMENT_BEGIN) {
            DetailAST close = ast.findFirstToken(TokenTypes.BLOCK_COMMENT_END);
            end = close == null ? end : close.getLineNo();
        }

        if (Lines.blank(text, end + 1)) {
            log(end, "no blank line between a comment and the code it describes");
        }
    }
}
