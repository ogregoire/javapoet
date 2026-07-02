package be.imgn.javapoet;

import java.net.URI;
import java.util.List;
import javax.annotation.processing.Processor;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

final class TestCompiler {
  private TestCompiler() {}

  static JavaFileObject source(String fqcn, String... lines) {
    return new SimpleJavaFileObject(
        URI.create("string:///" + fqcn.replace('.', '/') + ".java"), JavaFileObject.Kind.SOURCE) {
      @Override public CharSequence getCharContent(boolean ignoreEncodingErrors) {
        return String.join("\n", lines);
      }
    };
  }

  static boolean compiles(JavaFileObject source, Processor... processors) {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    List<String> options;
    try {
      // Direct any .class output to a throwaway temp dir so nothing lands in the repo.
      options = List.of("-d", java.nio.file.Files.createTempDirectory("javapoet-tc").toString());
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    JavaCompiler.CompilationTask task = compiler.getTask(
        null, null, diagnostics, options, null, List.of(source));
    if (processors.length > 0) task.setProcessors(List.of(processors));
    return task.call();
  }
}
