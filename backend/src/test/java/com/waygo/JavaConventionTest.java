package com.waygo;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import javax.lang.model.element.Modifier;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

class JavaConventionTest {
  private static final Pattern TYPE = Pattern.compile("[A-Z][a-zA-Z0-9]*");
  private static final Pattern MEMBER = Pattern.compile("[a-z][a-zA-Z0-9]*");
  private static final Pattern CONSTANT = Pattern.compile("[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*");
  private static final Pattern PACKAGE = Pattern.compile("[a-z][a-z0-9]*(?:\\.[a-z][a-z0-9]*)*");
  private static final Pattern ENVIRONMENT_VALUE =
      Pattern.compile("(?i:^(?:https?://|jdbc:).*)|^(?:[a-z]:[/\\\\]|/Users/|/home/).*");

  @Test
  void productionJavaFollowsConventions() throws Exception {
    var violations = new ArrayList<String>();
    try (var files = Files.walk(Path.of("src/main/java"))) {
      for (var file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
        violations.addAll(inspect(file.toUri(), Files.readString(file)));
      }
    }
    assertThat(violations).isEmpty();
  }

  @Test
  void detectsViolationsAndAcceptsNamedLimits() throws Exception {
    var source =
        """
        package example;
        class bad_type {
          static final int badLimit = 5;
          boolean CanJoin(int seat_count) { return seat_count < 7; }
          static final String HOST = "https://example.invalid";
        }
        """;
    assertThat(inspect(URI.create("string:///Example.java"), source))
        .anyMatch(s -> s.contains("type: bad_type"))
        .anyMatch(s -> s.contains("constant: badLimit"))
        .anyMatch(s -> s.contains("method: CanJoin"))
        .anyMatch(s -> s.contains("variable: seat_count"))
        .anyMatch(s -> s.contains("unnamed numeric literal"))
        .anyMatch(s -> s.contains("environment-specific literal"));
    var valid =
        """
        package example;
        class TripPolicy {
          static final int MAX_SEATS = 5;
          boolean canJoin(int seats) { return seats >= 0 && seats < MAX_SEATS; }
        }
        """;
    assertThat(inspect(URI.create("string:///TripPolicy.java"), valid)).isEmpty();
  }

  private static List<String> inspect(URI uri, String source) throws Exception {
    var input =
        new SimpleJavaFileObject(uri, javax.tools.JavaFileObject.Kind.SOURCE) {
          @Override
          public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
          }
        };
    var compiler = ToolProvider.getSystemJavaCompiler();
    try (var manager = compiler.getStandardFileManager(null, null, null)) {
      var task =
          (JavacTask)
              compiler.getTask(null, manager, null, List.of("-proc:none"), null, List.of(input));
      var unit = task.parse().iterator().next();
      var scanner = new ConventionScanner(unit, Trees.instance(task).getSourcePositions());
      scanner.scan(unit, null);
      return scanner.violations;
    }
  }

  private static final class ConventionScanner extends TreePathScanner<Void, Void> {
    private final CompilationUnitTree unit;
    private final SourcePositions positions;
    private final List<String> violations = new ArrayList<>();

    ConventionScanner(CompilationUnitTree unit, SourcePositions positions) {
      this.unit = unit;
      this.positions = positions;
    }

    private void report(Tree node, String message) {
      long line = unit.getLineMap().getLineNumber(positions.getStartPosition(unit, node));
      violations.add(unit.getSourceFile().getName() + ":" + line + " " + message);
    }

    private void check(Tree node, String kind, CharSequence name, Pattern pattern) {
      if (!pattern.matcher(name).matches()) {
        report(node, kind + ": " + name);
      }
    }

    @Override
    public Void visitCompilationUnit(CompilationUnitTree node, Void unused) {
      if (node.getPackageName() != null) {
        check(node.getPackageName(), "package", node.getPackageName().toString(), PACKAGE);
      }
      return super.visitCompilationUnit(node, unused);
    }

    @Override
    public Void visitClass(ClassTree node, Void unused) {
      if (!node.getSimpleName().isEmpty()) {
        check(node, "type", node.getSimpleName(), TYPE);
      }
      return super.visitClass(node, unused);
    }

    @Override
    public Void visitMethod(MethodTree node, Void unused) {
      if (node.getReturnType() != null) {
        check(node, "method", node.getName(), MEMBER);
      }
      return super.visitMethod(node, unused);
    }

    private static boolean isConstant(VariableTree var, Tree owner) {
      return owner instanceof ClassTree type
          && (type.getKind() == Tree.Kind.INTERFACE
              || type.getKind() == Tree.Kind.ANNOTATION_TYPE
              || var.getModifiers()
                  .getFlags()
                  .containsAll(Set.of(Modifier.STATIC, Modifier.FINAL)));
    }

    @Override
    public Void visitVariable(VariableTree node, Void unused) {
      boolean constant = isConstant(node, getCurrentPath().getParentPath().getLeaf());
      check(node, constant ? "constant" : "variable", node.getName(), constant ? CONSTANT : MEMBER);
      return super.visitVariable(node, unused);
    }

    @Override
    public Void visitLiteral(LiteralTree node, Void unused) {
      if (node.getValue() instanceof String value && ENVIRONMENT_VALUE.matcher(value).matches()) {
        report(node, "environment-specific literal: inject configuration");
      }
      if (node.getValue() instanceof Number number
          && number.doubleValue() != 0
          && number.doubleValue() != 1
          && number.doubleValue() != -1
          && !inConstantExpression()) {
        report(node, "unnamed numeric literal: " + number);
      }
      return super.visitLiteral(node, unused);
    }

    private boolean inConstantExpression() {
      for (TreePath path = getCurrentPath().getParentPath();
          path != null;
          path = path.getParentPath()) {
        Tree tree = path.getLeaf();
        if (tree instanceof VariableTree var) {
          return isConstant(var, path.getParentPath().getLeaf());
        }
        if (tree instanceof LambdaExpressionTree
            || tree instanceof ClassTree
            || tree instanceof MethodTree) {
          return false;
        }
      }
      return false;
    }
  }
}
