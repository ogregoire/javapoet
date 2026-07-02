/*
 * Copyright (C) 2015 Square, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package be.imgn.javapoet;

import java.io.File;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.*;

@ExtendWith(CompilationExtension.class)
public final class JavaFileTest {

  private TypeElement getElement(Elements elements, Class<?> clazz) {
    return elements.getTypeElement(clazz.getCanonicalName());
  }

  @Test public void importStaticReadmeExample() {
    ClassName hoverboard = ClassName.get("com.mattel", "Hoverboard");
    ClassName namedBoards = ClassName.get("com.mattel", "Hoverboard", "Boards");
    ClassName list = ClassName.get("java.util", "List");
    ClassName arrayList = ClassName.get("java.util", "ArrayList");
    TypeName listOfHoverboards = ParameterizedTypeName.get(list, hoverboard);
    MethodSpec beyond = MethodSpec.methodBuilder("beyond")
        .returns(listOfHoverboards)
        .addStatement("$T result = new $T<>()", listOfHoverboards, arrayList)
        .addStatement("result.add($T.createNimbus(2000))", hoverboard)
        .addStatement("result.add($T.createNimbus(\"2001\"))", hoverboard)
        .addStatement("result.add($T.createNimbus($T.THUNDERBOLT))", hoverboard, namedBoards)
        .addStatement("$T.sort(result)", Collections.class)
        .addStatement("return result.isEmpty() ? $T.emptyList() : result", Collections.class)
        .build();
    TypeSpec hello = TypeSpec.classBuilder("HelloWorld")
        .addMethod(beyond)
        .build();
    JavaFile example = JavaFile.builder("com.example.helloworld", hello)
        .addStaticImport(hoverboard, "createNimbus")
        .addStaticImport(namedBoards, "*")
        .addStaticImport(Collections.class, "*")
        .build();
    assertThat(example).hasToString("""
            package com.example.helloworld;
            
            import static com.mattel.Hoverboard.Boards.*;
            import static com.mattel.Hoverboard.createNimbus;
            import static java.util.Collections.*;
            
            import com.mattel.Hoverboard;
            import java.util.ArrayList;
            import java.util.List;
            
            class HelloWorld {
              List<Hoverboard> beyond() {
                List<Hoverboard> result = new ArrayList<>();
                result.add(createNimbus(2000));
                result.add(createNimbus("2001"));
                result.add(createNimbus(THUNDERBOLT));
                sort(result);
                return result.isEmpty() ? emptyList() : result;
              }
            }
            """);
  }
  @Test public void importStaticForCrazyFormatsWorks() {
    MethodSpec method = MethodSpec.methodBuilder("method").build();
    JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addStaticBlock(CodeBlock.builder()
                .addStatement("$T", Runtime.class)
                .addStatement("$T.a()", Runtime.class)
                .addStatement("$T.X", Runtime.class)
                .addStatement("$T$T", Runtime.class, Runtime.class)
                .addStatement("$T.$T", Runtime.class, Runtime.class)
                .addStatement("$1T$1T", Runtime.class)
                .addStatement("$1T$2L$1T", Runtime.class, "?")
                .addStatement("$1T$2L$2S$1T", Runtime.class, "?")
                .addStatement("$1T$2L$2S$1T$3N$1T", Runtime.class, "?", method)
                .addStatement("$T$L", Runtime.class, "?")
                .addStatement("$T$S", Runtime.class, "?")
                .addStatement("$T$N", Runtime.class, method)
                .build())
            .build())
        .addStaticImport(Runtime.class, "*")
        .build()
        .toString(); // don't look at the generated code...
  }

  @Test public void importStaticMixed() {
    JavaFile source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addStaticBlock(CodeBlock.builder()
                .addStatement("assert $1T.valueOf(\"BLOCKED\") == $1T.BLOCKED", Thread.State.class)
                .addStatement("$T.gc()", System.class)
                .addStatement("$1T.out.println($1T.nanoTime())", System.class)
                .build())
            .addMethod(MethodSpec.constructorBuilder()
                .addParameter(Thread.State[].class, "states")
                .varargs(true)
                .build())
            .build())
        .addStaticImport(Thread.State.BLOCKED)
        .addStaticImport(System.class, "*")
        .addStaticImport(Thread.State.class, "valueOf")
        .build();
    assertThat(source).hasToString("""
            package com.squareup.tacos;
            
            import static java.lang.System.*;
            import static java.lang.Thread.State.BLOCKED;
            import static java.lang.Thread.State.valueOf;
            
            import java.lang.Thread;
            
            class Taco {
              static {
                assert valueOf("BLOCKED") == BLOCKED;
                gc();
                out.println(nanoTime());
              }
            
              Taco(Thread.State... states) {
              }
            }
            """);
  }

  @Disabled("addStaticImport doesn't support members with $L")
  @Test public void importStaticDynamic() {
    JavaFile source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addMethod(MethodSpec.methodBuilder("main")
                .addStatement("$T.$L.println($S)", System.class, "out", "hello")
                .build())
            .build())
        .addStaticImport(System.class, "out")
        .build();
    assertThat(source).hasToString("""
            package com.squareup.tacos;
            
            import static java.lang.System.out;
            
            class Taco {
              void main() {
                out.println("hello");
              }
            }
            """);
  }

  @Test public void importStaticNone() {
    assertThat(JavaFile.builder("readme", importStaticTypeSpec("Util"))
        .build()).hasToString("""
            package readme;
            
            import java.lang.System;
            import java.util.concurrent.TimeUnit;
            
            class Util {
              public static long minutesToSeconds(long minutes) {
                System.gc();
                return TimeUnit.SECONDS.convert(minutes, TimeUnit.MINUTES);
              }
            }
            """);
  }

  @Test public void importStaticOnce() {
    assertThat(JavaFile.builder("readme", importStaticTypeSpec("Util"))
        .addStaticImport(TimeUnit.SECONDS)
        .build()).hasToString("""
            package readme;
            
            import static java.util.concurrent.TimeUnit.SECONDS;
            
            import java.lang.System;
            import java.util.concurrent.TimeUnit;
            
            class Util {
              public static long minutesToSeconds(long minutes) {
                System.gc();
                return SECONDS.convert(minutes, TimeUnit.MINUTES);
              }
            }
            """);
  }

  @Test public void importStaticTwice() {
    assertThat(JavaFile.builder("readme", importStaticTypeSpec("Util"))
        .addStaticImport(TimeUnit.SECONDS)
        .addStaticImport(TimeUnit.MINUTES)
        .build()).hasToString("""
            package readme;
            
            import static java.util.concurrent.TimeUnit.MINUTES;
            import static java.util.concurrent.TimeUnit.SECONDS;
            
            import java.lang.System;
            
            class Util {
              public static long minutesToSeconds(long minutes) {
                System.gc();
                return SECONDS.convert(minutes, MINUTES);
              }
            }
            """);
  }

  @Test public void importStaticUsingWildcards() {
    assertThat(JavaFile.builder("readme", importStaticTypeSpec("Util"))
        .addStaticImport(TimeUnit.class, "*")
        .addStaticImport(System.class, "*")
        .build()).hasToString("""
            package readme;
            
            import static java.lang.System.*;
            import static java.util.concurrent.TimeUnit.*;
            
            class Util {
              public static long minutesToSeconds(long minutes) {
                gc();
                return SECONDS.convert(minutes, MINUTES);
              }
            }
            """);
  }

  private TypeSpec importStaticTypeSpec(String name) {
    MethodSpec method = MethodSpec.methodBuilder("minutesToSeconds")
        .addModifiers(Modifier.PUBLIC, Modifier.STATIC)
        .returns(long.class)
        .addParameter(long.class, "minutes")
        .addStatement("$T.gc()", System.class)
        .addStatement("return $1T.SECONDS.convert(minutes, $1T.MINUTES)", TimeUnit.class)
        .build();
    return TypeSpec.classBuilder(name).addMethod(method).build();

  }
  @Test public void noImports() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco").build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class Taco {
            }
            """);
  }

  @Test public void singleImport() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(Date.class, "madeFreshDate")
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import java.util.Date;
            
            class Taco {
              Date madeFreshDate;
            }
            """);
  }

  @Test public void conflictingImports() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(Date.class, "madeFreshDate")
            .addField(ClassName.get("java.sql", "Date"), "madeFreshDatabaseDate")
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import java.util.Date;
            
            class Taco {
              Date madeFreshDate;
            
              java.sql.Date madeFreshDatabaseDate;
            }
            """);
  }

  @Test public void annotatedTypeParam() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(ParameterizedTypeName.get(ClassName.get(List.class),
                ClassName.get("com.squareup.meat", "Chorizo")
                    .annotated(AnnotationSpec.builder(ClassName.get("com.squareup.tacos", "Spicy"))
                        .build())), "chorizo")
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import com.squareup.meat.Chorizo;
            import java.util.List;
            
            class Taco {
              List<@Spicy Chorizo> chorizo;
            }
            """);
  }

  @Test public void skipJavaLangImportsWithConflictingClassLast() throws Exception {
    // Whatever is used first wins! In this case the Float in java.lang is imported.
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(ClassName.get("java.lang", "Float"), "litres")
            .addField(ClassName.get("com.squareup.soda", "Float"), "beverage")
            .build())
        .skipJavaLangImports(true)
        .build()
        .toString();
    assertThat(source).isEqualTo("package com.squareup.tacos;\n"
        + "\n"
        + "class Taco {\n"
        + "  Float litres;\n"
        + "\n"
        + "  com.squareup.soda.Float beverage;\n" // Second 'Float' is fully qualified.
        + "}\n");
  }

  @Test public void skipJavaLangImportsWithConflictingClassFirst() throws Exception {
    // Whatever is used first wins! In this case the Float in com.squareup.soda is imported.
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(ClassName.get("com.squareup.soda", "Float"), "beverage")
            .addField(ClassName.get("java.lang", "Float"), "litres")
            .build())
        .skipJavaLangImports(true)
        .build()
        .toString();
    assertThat(source).isEqualTo("package com.squareup.tacos;\n"
        + "\n"
        + "import com.squareup.soda.Float;\n"
        + "\n"
        + "class Taco {\n"
        + "  Float beverage;\n"
        + "\n"
        + "  java.lang.Float litres;\n" // Second 'Float' is fully qualified.
        + "}\n");
  }

  @Test public void conflictingParentName() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("A")
            .addType(TypeSpec.classBuilder("B")
                .addType(TypeSpec.classBuilder("Twin").build())
                .addType(TypeSpec.classBuilder("C")
                    .addField(ClassName.get("com.squareup.tacos", "A", "Twin", "D"), "d")
                    .build())
                .build())
            .addType(TypeSpec.classBuilder("Twin")
                .addType(TypeSpec.classBuilder("D")
                    .build())
                .build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class A {
              class B {
                class Twin {
                }
            
                class C {
                  A.Twin.D d;
                }
              }
            
              class Twin {
                class D {
                }
              }
            }
            """);
  }

  @Test public void conflictingChildName() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("A")
            .addType(TypeSpec.classBuilder("B")
                .addType(TypeSpec.classBuilder("C")
                    .addField(ClassName.get("com.squareup.tacos", "A", "Twin", "D"), "d")
                    .addType(TypeSpec.classBuilder("Twin").build())
                    .build())
                .build())
            .addType(TypeSpec.classBuilder("Twin")
                .addType(TypeSpec.classBuilder("D")
                    .build())
                .build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class A {
              class B {
                class C {
                  A.Twin.D d;
            
                  class Twin {
                  }
                }
              }
            
              class Twin {
                class D {
                }
              }
            }
            """);
  }

  @Test public void conflictingNameOutOfScope() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("A")
            .addType(TypeSpec.classBuilder("B")
                .addType(TypeSpec.classBuilder("C")
                    .addField(ClassName.get("com.squareup.tacos", "A", "Twin", "D"), "d")
                    .addType(TypeSpec.classBuilder("Nested")
                        .addType(TypeSpec.classBuilder("Twin").build())
                        .build())
                    .build())
                .build())
            .addType(TypeSpec.classBuilder("Twin")
                .addType(TypeSpec.classBuilder("D")
                    .build())
                .build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class A {
              class B {
                class C {
                  Twin.D d;
            
                  class Nested {
                    class Twin {
                    }
                  }
                }
              }
            
              class Twin {
                class D {
                }
              }
            }
            """);
  }

  @Test public void nestedClassAndSuperclassShareName() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .superclass(ClassName.get("com.squareup.wire", "Message"))
            .addType(TypeSpec.classBuilder("Builder")
                .superclass(ClassName.get("com.squareup.wire", "Message", "Builder"))
                .build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import com.squareup.wire.Message;
            
            class Taco extends Message {
              class Builder extends Message.Builder {
              }
            }
            """);
  }

  @Test public void classAndSuperclassShareName() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .superclass(ClassName.get("com.taco.bell", "Taco"))
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class Taco extends com.taco.bell.Taco {
            }
            """);
  }

  @Test public void conflictingAnnotation() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addAnnotation(ClassName.get("com.taco.bell", "Taco"))
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            @com.taco.bell.Taco
            class Taco {
            }
            """);
  }

  @Test public void conflictingAnnotationReferencedClass() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addAnnotation(AnnotationSpec.builder(ClassName.get("com.squareup.tacos", "MyAnno"))
                .addMember("value", "$T.class", ClassName.get("com.taco.bell", "Taco"))
                .build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            @MyAnno(com.taco.bell.Taco.class)
            class Taco {
            }
            """);
  }

  @Test public void conflictingTypeVariableBound() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addTypeVariable(
                TypeVariableName.get("T", ClassName.get("com.taco.bell", "Taco")))
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class Taco<T extends com.taco.bell.Taco> {
            }
            """);
  }

  @Test public void superclassReferencesSelf() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .superclass(ParameterizedTypeName.get(
                ClassName.get(Comparable.class), ClassName.get("com.squareup.tacos", "Taco")))
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import java.lang.Comparable;
            
            class Taco extends Comparable<Taco> {
            }
            """);
  }

  /** https://github.com/square/javapoet/issues/366 */
  @Test public void annotationIsNestedClass() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("TestComponent")
            .addAnnotation(ClassName.get("dagger", "Component"))
            .addType(TypeSpec.classBuilder("Builder")
                .addAnnotation(ClassName.get("dagger", "Component", "Builder"))
                .build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import dagger.Component;
            
            @Component
            class TestComponent {
              @Component.Builder
              class Builder {
              }
            }
            """);
  }

  @Test public void defaultPackage() throws Exception {
    String source = JavaFile.builder("",
        TypeSpec.classBuilder("HelloWorld")
            .addMethod(MethodSpec.methodBuilder("main")
                .addModifiers(Modifier.PUBLIC, Modifier.STATIC)
                .addParameter(String[].class, "args")
                .addCode("$T.out.println($S);\n", System.class, "Hello World!")
                .build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            import java.lang.String;
            import java.lang.System;
            
            class HelloWorld {
              public static void main(String[] args) {
                System.out.println("Hello World!");
              }
            }
            """);
  }

  @Test public void defaultPackageTypesAreNotImported() throws Exception {
    String source = JavaFile.builder("hello",
          TypeSpec.classBuilder("World").addSuperinterface(ClassName.get("", "Test")).build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package hello;
            
            class World implements Test {
            }
            """);
  }

  @Test public void topOfFileComment() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco").build())
        .addFileComment("Generated $L by JavaPoet. DO NOT EDIT!", "2015-01-13")
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            // Generated 2015-01-13 by JavaPoet. DO NOT EDIT!
            package com.squareup.tacos;
            
            class Taco {
            }
            """);
  }

  @Test public void emptyLinesInTopOfFileComment() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco").build())
        .addFileComment("\nGENERATED FILE:\n\nDO NOT EDIT!\n")
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            //
            // GENERATED FILE:
            //
            // DO NOT EDIT!
            //
            package com.squareup.tacos;
            
            class Taco {
            }
            """);
  }

  @Test public void packageClassConflictsWithNestedClass() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(ClassName.get("com.squareup.tacos", "A"), "a")
            .addType(TypeSpec.classBuilder("A").build())
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class Taco {
              com.squareup.tacos.A a;
            
              class A {
              }
            }
            """);
  }

  @Test public void packageClassConflictsWithSuperlass() throws Exception {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .superclass(ClassName.get("com.taco.bell", "A"))
            .addField(ClassName.get("com.squareup.tacos", "A"), "a")
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class Taco extends com.taco.bell.A {
              A a;
            }
            """);
  }

  @Test public void modifyStaticImports() throws Exception {
    JavaFile.Builder builder = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .build())
            .addStaticImport(File.class, "separator");

    builder.staticImports.clear();
    builder.staticImports.add(File.class.getCanonicalName() + ".separatorChar");

    String source = builder.build().toString();

    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import static java.io.File.separatorChar;
            
            class Taco {
            }
            """);
  }

  @Test public void alwaysQualifySimple() {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(Thread.class, "thread")
            .alwaysQualify("Thread")
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class Taco {
              java.lang.Thread thread;
            }
            """);
  }

  @Test public void alwaysQualifySupersedesJavaLangImports() {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            .addField(Thread.class, "thread")
            .alwaysQualify("Thread")
            .build())
        .skipJavaLangImports(true)
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            class Taco {
              java.lang.Thread thread;
            }
            """);
  }

  @Test public void avoidClashesWithNestedClasses_viaClass() {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            // These two should get qualified
            .addField(ClassName.get("other", "NestedTypeA"), "nestedA")
            .addField(ClassName.get("other", "NestedTypeB"), "nestedB")
            // This one shouldn't since it's not a nested type of Foo
            .addField(ClassName.get("other", "NestedTypeC"), "nestedC")
            // This one shouldn't since we only look at nested types
            .addField(ClassName.get("other", "Foo"), "foo")
            .avoidClashesWithNestedClasses(Foo.class)
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import other.Foo;
            import other.NestedTypeC;
            
            class Taco {
              other.NestedTypeA nestedA;
            
              other.NestedTypeB nestedB;
            
              NestedTypeC nestedC;
            
              Foo foo;
            }
            """);
  }

  @Test public void avoidClashesWithNestedClasses_viaTypeElement(Elements elements) {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            // These two should get qualified
            .addField(ClassName.get("other", "NestedTypeA"), "nestedA")
            .addField(ClassName.get("other", "NestedTypeB"), "nestedB")
            // This one shouldn't since it's not a nested type of Foo
            .addField(ClassName.get("other", "NestedTypeC"), "nestedC")
            // This one shouldn't since we only look at nested types
            .addField(ClassName.get("other", "Foo"), "foo")
            .avoidClashesWithNestedClasses(getElement(elements, Foo.class))
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import other.Foo;
            import other.NestedTypeC;
            
            class Taco {
              other.NestedTypeA nestedA;
            
              other.NestedTypeB nestedB;
            
              NestedTypeC nestedC;
            
              Foo foo;
            }
            """);
  }

  @Test public void avoidClashesWithNestedClasses_viaSuperinterfaceType() {
    String source = JavaFile.builder("com.squareup.tacos",
        TypeSpec.classBuilder("Taco")
            // These two should get qualified
            .addField(ClassName.get("other", "NestedTypeA"), "nestedA")
            .addField(ClassName.get("other", "NestedTypeB"), "nestedB")
            // This one shouldn't since it's not a nested type of Foo
            .addField(ClassName.get("other", "NestedTypeC"), "nestedC")
            // This one shouldn't since we only look at nested types
            .addField(ClassName.get("other", "Foo"), "foo")
            .addType(TypeSpec.classBuilder("NestedTypeA").build())
            .addType(TypeSpec.classBuilder("NestedTypeB").build())
            .addSuperinterface(FooInterface.class)
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package com.squareup.tacos;
            
            import be.imgn.javapoet.JavaFileTest;
            import other.Foo;
            import other.NestedTypeC;
            
            class Taco implements JavaFileTest.FooInterface {
              other.NestedTypeA nestedA;
            
              other.NestedTypeB nestedB;
            
              NestedTypeC nestedC;
            
              Foo foo;
            
              class NestedTypeA {
              }
            
              class NestedTypeB {
              }
            }
            """);
  }

  static class Foo {
    static class NestedTypeA {

    }
    static class NestedTypeB {

    }
  }

  interface FooInterface {
    class NestedTypeA {

    }
    class NestedTypeB {

    }
  }

  private TypeSpec.Builder childTypeBuilder() {
    return TypeSpec.classBuilder("Child")
        .addMethod(MethodSpec.methodBuilder("optionalString")
            .returns(ParameterizedTypeName.get(Optional.class, String.class))
            .addStatement("return $T.empty()", Optional.class)
            .build())
        .addMethod(MethodSpec.methodBuilder("pattern")
            .returns(Pattern.class)
            .addStatement("return null")
            .build());
  }

  @Test
  public void avoidClashes_parentChild_superclass_type() {
    String source = JavaFile.builder("be.imgn.javapoet",
        childTypeBuilder().superclass(Parent.class).build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package be.imgn.javapoet;
            
            import java.lang.String;
            
            class Child extends JavaFileTest.Parent {
              java.util.Optional<String> optionalString() {
                return java.util.Optional.empty();
              }
            
              java.util.regex.Pattern pattern() {
                return null;
              }
            }
            """);
  }

  @Test
  public void avoidClashes_parentChild_superclass_typeMirror(Elements elements) {
    String source = JavaFile.builder("be.imgn.javapoet",
        childTypeBuilder().superclass(getElement(elements, Parent.class).asType()).build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package be.imgn.javapoet;
            
            import java.lang.String;
            
            class Child extends JavaFileTest.Parent {
              java.util.Optional<String> optionalString() {
                return java.util.Optional.empty();
              }
            
              java.util.regex.Pattern pattern() {
                return null;
              }
            }
            """);
  }

  @Test
  public void avoidClashes_parentChild_superinterface_type() {
    String source = JavaFile.builder("be.imgn.javapoet",
        childTypeBuilder().addSuperinterface(ParentInterface.class).build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package be.imgn.javapoet;
            
            import java.lang.String;
            import java.util.regex.Pattern;
            
            class Child implements JavaFileTest.ParentInterface {
              java.util.Optional<String> optionalString() {
                return java.util.Optional.empty();
              }
            
              Pattern pattern() {
                return null;
              }
            }
            """);
  }

  @Test
  public void avoidClashes_parentChild_superinterface_typeMirror(Elements elements) {
    String source = JavaFile.builder("be.imgn.javapoet",
        childTypeBuilder()
            .addSuperinterface(getElement(elements, ParentInterface.class).asType()).build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package be.imgn.javapoet;
            
            import java.lang.String;
            import java.util.regex.Pattern;
            
            class Child implements JavaFileTest.ParentInterface {
              java.util.Optional<String> optionalString() {
                return java.util.Optional.empty();
              }
            
              Pattern pattern() {
                return null;
              }
            }
            """);
  }

  // Regression test for https://github.com/square/javapoet/issues/77
  // This covers class and inheritance
  static class Parent implements ParentInterface {
    static class Pattern {

    }
  }

  interface ParentInterface {
    class Optional {

    }
  }

  // Regression test for case raised here: https://github.com/square/javapoet/issues/77#issuecomment-519972404
  @Test
  public void avoidClashes_mapEntry() {
    String source = JavaFile.builder("be.imgn.javapoet",
        TypeSpec.classBuilder("MapType")
            .addMethod(MethodSpec.methodBuilder("optionalString")
                .returns(ClassName.get("com.foo", "Entry"))
                .addStatement("return null")
                .build())
            .addSuperinterface(Map.class)
            .build())
        .build()
        .toString();
    assertThat(source).isEqualTo("""
            package be.imgn.javapoet;
            
            import java.util.Map;
            
            class MapType implements Map {
              com.foo.Entry optionalString() {
                return null;
              }
            }
            """);
  }

  @Test public void recordFile() {
    JavaFile file = JavaFile.builder("com.squareup.tacos",
        TypeSpec.recordBuilder("Taco")
            .recordConstructor(MethodSpec.compactConstructorBuilder()
                .addParameter(ParameterizedTypeName.get(List.class, String.class), "toppings")
                .addParameter(Date.class, "madeFreshDate")
                .build())
            .build())
        .build();
    assertThat(file).hasToString("""
            package com.squareup.tacos;
            
            import java.lang.String;
            import java.util.Date;
            import java.util.List;
            
            record Taco(List<String> toppings, Date madeFreshDate) {
            }
            """);
  }
}
