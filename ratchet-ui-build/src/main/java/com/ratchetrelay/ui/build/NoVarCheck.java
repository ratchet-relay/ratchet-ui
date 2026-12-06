package com.ratchetrelay.ui.build;

import com.puppycrawl.tools.checkstyle.api.AbstractCheck;
import com.puppycrawl.tools.checkstyle.api.DetailAST;
import com.puppycrawl.tools.checkstyle.api.TokenTypes;

/**
 * No {@code var}: every type is written out (local variables, lambda parameters, resources,
 * patterns).
 */
public final class NoVarCheck extends AbstractCheck {

    private static final int[] TOKENS = {TokenTypes.TYPE};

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
        DetailAST type = ast.getFirstChild();

        if (type != null
                && type.getNextSibling() == null
                && type.getType() == TokenTypes.IDENT
                && "var".equals(type.getText())) {
            log(ast, "write the type instead of var");
        }
    }
}
