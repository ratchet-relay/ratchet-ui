package com.ratchetrelay.ui.build;

import com.puppycrawl.tools.checkstyle.api.AbstractCheck;
import com.puppycrawl.tools.checkstyle.api.DetailAST;
import com.puppycrawl.tools.checkstyle.api.TokenTypes;

/**
 * A control structure statement ({@code if}, {@code switch}, {@code for}, {@code while}, {@code
 * do}, {@code try}, {@code synchronized}) has a blank line before and after it, unless it starts or
 * ends its block. An {@code if}/{@code else} chain, {@code try}/{@code catch}/{@code finally} and
 * {@code do}/{@code while} are one structure each; the {@code case} labels of a {@code switch} end
 * a block. A {@code switch} used as a value is not a statement and is not checked. A comment above
 * a structure belongs to it, so the blank line goes above the comment.
 */
public final class BlankLinesAroundControlCheck extends AbstractCheck {

    private static final int[] TOKENS = {
        TokenTypes.LITERAL_IF,
        TokenTypes.LITERAL_SWITCH,
        TokenTypes.LITERAL_FOR,
        TokenTypes.LITERAL_WHILE,
        TokenTypes.LITERAL_DO,
        TokenTypes.LITERAL_TRY,
        TokenTypes.LITERAL_SYNCHRONIZED,
    };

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
        if (ast.getParent() == null || ast.getParent().getType() != TokenTypes.SLIST) {
            return;
        }

        String[] text = getLines();
        String name = ast.getText();
        DetailAST before = ast.getPreviousSibling();

        if (before != null && !Lines.blankBetween(text, Lines.last(before), ast.getLineNo())) {
            log(
                    ast.getLineNo(),
                    "a blank line goes before this " + name + " (above its comment, if any)");
        }

        DetailAST after = ast.getNextSibling();
        int end = Lines.last(ast);

        if (after != null
                && after.getType() != TokenTypes.RCURLY
                && !Lines.blankBetween(text, end, Lines.first(after))) {
            log(
                    end,
                    "a blank line goes after this "
                            + name
                            + " (the one starting on line "
                            + ast.getLineNo()
                            + ")");
        }
    }
}
