package com.ratchetrelay.ui.build;

import com.puppycrawl.tools.checkstyle.api.AbstractCheck;
import com.puppycrawl.tools.checkstyle.api.DetailAST;
import com.puppycrawl.tools.checkstyle.api.TokenTypes;
import java.util.BitSet;

/**
 * No line of code is indented more than {@link #setMax max} spaces (20 by default: ten levels). The
 * formatter wraps deeply nested code into lines that are hard to read; such code is restructured
 * instead (a named method, class or local variable, one statement per call). Comments and the lines
 * inside a text block are not checked.
 */
public final class MaxIndentCheck extends AbstractCheck {

  private static final int[] TOKENS = {
    TokenTypes.SINGLE_LINE_COMMENT,
    TokenTypes.BLOCK_COMMENT_BEGIN,
    TokenTypes.TEXT_BLOCK_LITERAL_BEGIN
  };

  private int max = 20;
  private BitSet skipped = new BitSet();

  /**
   * @param max the deepest indent allowed, in spaces
   */
  public void setMax(int max) {
    this.max = max;
  }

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
  public void beginTree(DetailAST root) {
    skipped = new BitSet();
  }

  @Override
  public void visitToken(DetailAST ast) {
    int start = ast.getLineNo();
    int end = Lines.last(ast);
    String first = getLines()[start - 1];
    boolean codeBefore = !first.substring(0, Math.min(ast.getColumnNo(), first.length())).isBlank();

    // A line with code before a comment or a text block's quotes is still checked.
    if (codeBefore || ast.getType() == TokenTypes.TEXT_BLOCK_LITERAL_BEGIN) {
      start++;
    }

    skipped.set(start, end + 1);
  }

  @Override
  public void finishTree(DetailAST root) {
    String[] text = getLines();

    for (int line = 1; line <= text.length; line++) {
      String s = text[line - 1];
      int indent = s.length() - s.stripLeading().length();

      if (!skipped.get(line) && !s.isBlank() && indent > max) {
        log(
            line,
            "indented "
                + indent
                + " spaces, more than "
                + max
                + ": restructure (a named method, class or variable) instead of nesting so deep");
      }
    }
  }
}
