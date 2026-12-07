package com.ratchetrelay.ui.build;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.puppycrawl.tools.checkstyle.Checker;
import com.puppycrawl.tools.checkstyle.DefaultConfiguration;
import com.puppycrawl.tools.checkstyle.api.AuditEvent;
import com.puppycrawl.tools.checkstyle.api.AuditListener;
import com.puppycrawl.tools.checkstyle.api.CheckstyleException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The checks on small sources: the lines each one reports. */
class ChecksTest {

  @TempDir Path temp;

  @Test
  void controlStructuresNeedBlankLinesAround() throws Exception {
    String source =
        """
        class A {
            int f(int x) {
                if (x > 0) {
                    x++;
                } else if (x < 0) {
                    x--;
                } else {
                    x = 1;
                }

                int y = x;
                for (int i = 0; i < y; i++) {
                    x += i;
                }
                // the loop's comment
                while (x > 100) {
                    x /= 2;
                }
                y = x;

                // hugs its try; the blank line is above it
                try {
                    y++;
                } finally {
                    x++;
                }

                do {
                    x--;
                } while (x > 10);
                switch (x) {
                    case 1:
                        if (y > 0) {
                            y = 0;
                        }
                    default:
                        break;
                }

                int z = switch (y) {
                    case 0 -> 1;
                    default -> 2;
                };
                Runnable r = () -> {
                    if (z > 0) {
                        return;
                    }
                };
                return x + z;
            }
        }
        """;
    assertEquals(
        List.of(
            "12: a blank line goes before this for (above its comment, if any)",
            "14: a blank line goes after this for (the one starting on line 12)",
            "16: a blank line goes before this while (above its comment, if any)",
            "18: a blank line goes after this while (the one starting on line 16)",
            "30: a blank line goes after this do (the one starting on line 28)",
            "31: a blank line goes before this switch (above its comment, if any)"),
        check(BlankLinesAroundControlCheck.class, source));
  }

  @Test
  void commentsHugTheirCode() throws Exception {
    String source =
        """
        /** The class. */

        class A {
            /** Fine. */
            int a;

            /*
             * A block comment.
             */

            int b; // trailing comments are not checked

            // fine
            // still fine
            int c;
            // not fine

            int d;
        }
        """;
    assertEquals(
        List.of(
            "1: no blank line between a comment and the code it describes",
            "9: no blank line between a comment and the code it describes",
            "16: no blank line between a comment and the code it describes"),
        check(CommentHugsCodeCheck.class, source));
  }

  @Test
  void noVar() throws Exception {
    String source =
        """
        import java.util.List;
        import java.util.function.BiFunction;

        class A {
            int f(List<String> names) {
                var count = 0;
                for (var n : names) {
                    count += n.length();
                }

                BiFunction<Integer, Integer, Integer> add = (var x, var y) -> x + y;
                String varName = "var";
                return add.apply(count, varName.length());
            }
        }
        """;
    assertEquals(
        List.of(
            "6: write the type instead of var",
            "7: write the type instead of var",
            "11: write the type instead of var",
            "11: write the type instead of var"),
        check(NoVarCheck.class, source));
  }

  @Test
  void noDeepIndents() throws Exception {
    String source =
        """
        class A {
          String f(int x) {
            String text =
                \"""
                                    text lines are not checked
                \""";
                            // nor comments that start the line
            return x > 0
                ? text
                                 + "too deep"
                : text; // trailing comments do not hide code
          }
          int g() {
            return 1 +
                             2; // too deep, with a trailing comment
          }
        }
        """;
    assertEquals(
        List.of(
            "10: indented 25 spaces, more than 20: restructure (a named method, class or variable)"
                + " instead of nesting so deep",
            "15: indented 21 spaces, more than 20: restructure (a named method, class or variable)"
                + " instead of nesting so deep"),
        check(MaxIndentCheck.class, source));
  }

  @Test
  void controllersAreDocumented() throws Exception {
    String source =
        """
        @RestController
        @Tag(name = "Fine")
        class A {
            @Operation(summary = "Fine.")
            @GetMapping("/a")
            String a() { return "a"; }

            @PostMapping("/b")
            void b() {}

            @org.springframework.web.bind.annotation.DeleteMapping("/c")
            void c() {}

            void notAnEndpoint() {}
        }

        @RestController
        class B {
            @io.swagger.v3.oas.annotations.Operation(summary = "Fine.")
            @RequestMapping("/d")
            void d() {}
        }

        class NotAController {
            @GetMapping("/e")
            void e() {}
        }
        """;
    assertEquals(
        List.of(
            "8: an endpoint needs @Operation (its summary in the OpenAPI document)",
            "11: an endpoint needs @Operation (its summary in the OpenAPI document)",
            "17: a REST controller needs @Tag (the OpenAPI document groups its endpoints by it)"),
        check(ApiDocumentedCheck.class, source));
  }

  private List<String> check(Class<?> check, String source)
      throws IOException, CheckstyleException {
    Path file = temp.resolve("A.java");
    Files.writeString(file, source, StandardCharsets.UTF_8);
    DefaultConfiguration walker = new DefaultConfiguration("TreeWalker");
    walker.addChild(new DefaultConfiguration(check.getName()));
    DefaultConfiguration root = new DefaultConfiguration("Checker");
    root.addProperty("charset", "UTF-8");
    root.addChild(walker);
    Checker checker = new Checker();
    checker.setModuleClassLoader(Checker.class.getClassLoader());
    checker.configure(root);
    List<String> found = new ArrayList<>();
    checker.addListener(
        new AuditListener() {
          @Override
          public void auditStarted(AuditEvent event) {}

          @Override
          public void auditFinished(AuditEvent event) {}

          @Override
          public void fileStarted(AuditEvent event) {}

          @Override
          public void fileFinished(AuditEvent event) {}

          @Override
          public void addError(AuditEvent event) {
            found.add(event.getLine() + ": " + event.getMessage());
          }

          @Override
          public void addException(AuditEvent event, Throwable throwable) {
            throw new IllegalStateException(throwable);
          }
        });

    try {
      checker.process(List.of(file.toFile()));
    } finally {
      checker.destroy();
    }

    found.sort(Comparator.comparingInt(f -> Integer.parseInt(f.substring(0, f.indexOf(':')))));
    return found;
  }
}
