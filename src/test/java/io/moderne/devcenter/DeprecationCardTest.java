/*
 * Copyright 2026 the original author or authors.
 * <p>
 * Licensed under the Moderne Source Available License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * https://docs.moderne.io/licensing/moderne-source-available-license
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.moderne.devcenter;

import io.moderne.devcenter.table.UpgradesAndMigrations;
import org.junit.jupiter.api.Test;
import org.openrewrite.java.JavaParser;
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.groovy.Assertions.groovy;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.kotlin.Assertions.kotlin;
import static org.openrewrite.scala.Assertions.scala;
import static org.openrewrite.test.SourceSpecs.text;

class DeprecationCardTest implements RewriteTest {

    @Override
    public void defaults(RecipeSpec spec) {
        spec.recipe(new DeprecationCard());
    }

    @Test
    void noDeprecations() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.Completed, spec),
          //language=java
          java(
            """
              import java.util.List;
              class A {
                  int size(List<String> list) {
                      return list.size();
                  }
              }
              """
          )
        );
    }

    @Test
    void callsDeprecatedJdkMethod() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  void stop(Thread thread) {
                      thread.stop();
                  }
              }
              """
          )
        );
    }

    @Test
    void callsDeprecatedConstructor() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  Integer box(int i) {
                      return new Integer(i);
                  }
              }
              """
          )
        );
    }

    @Test
    void referencesDeprecatedType() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              package com.example;
              @Deprecated
              public class Old {
              }
              """
          ),
          //language=java
          java(
            """
              import com.example.Old;
              class A {
                  Old old;
              }
              """
          )
        );
    }

    @Test
    void importOfDeprecatedTypeIsNotAUse() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.DefinesDeprecated, spec),
          //language=java
          java(
            """
              package com.example;
              @Deprecated
              public class Old {
              }
              """
          ),
          //language=java
          java(
            """
              import com.example.Old;
              class A {
              }
              """
          )
        );
    }

    @Test
    void readsDeprecatedField() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  static int OLD = 1;
              }
              """
          ),
          //language=java
          java(
            """
              class B {
                  int value() {
                      return A.OLD;
                  }
              }
              """
          )
        );
    }

    @Test
    void definesDeprecatedMethod() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.DefinesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  void old() {
                  }

                  void current() {
                  }
              }
              """
          )
        );
    }

    @Test
    void definesDeprecatedFieldAndEnumConstant() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.DefinesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  static final int OLD = 1;
              }
              """
          ),
          //language=java
          java(
            """
              enum Color {
                  @Deprecated
                  GREY,
                  GRAY
              }
              """
          )
        );
    }

    @Test
    void usesWithinDeprecatedCodeAreIgnored() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.DefinesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  void old() {
                  }

                  @Deprecated
                  void older(Thread thread) {
                      old();
                      thread.stop();
                  }
              }
              """
          ),
          //language=java
          java(
            """
              @Deprecated
              class B {
                  void delegate(A a) {
                      a.old();
                  }
              }
              """
          )
        );
    }

    @Test
    void callingOwnDeprecatedMethodFromCurrentCodeIsAUse() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  void old() {
                  }

                  void current() {
                      old();
                  }
              }
              """
          )
        );
    }

    @Test
    void useInAnyFileOutranksDefinitionsElsewhere() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  void old() {
                  }
              }
              """
          ),
          //language=java
          java(
            """
              class B {
                  void stop(Thread thread) {
                      thread.stop();
                  }
              }
              """
          ),
          //language=java
          java(
            """
              class C {
              }
              """
          )
        );
    }

    @Test
    void referencesDeprecatedMethod() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              import java.util.List;
              class A {
                  void stopAll(List<Thread> threads) {
                      threads.forEach(Thread::stop);
                  }
              }
              """
          )
        );
    }

    @Test
    void extendsDeprecatedClass() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              @Deprecated
              class Old {
              }
              """
          ),
          //language=java
          java(
            """
              class A extends Old {
              }
              """
          )
        );
    }

    @Test
    void staticallyImportedDeprecatedField() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              package com.example;
              public class Constants {
                  @Deprecated
                  public static final int OLD = 1;
              }
              """
          ),
          //language=java
          java(
            """
              import static com.example.Constants.OLD;
              class A {
                  int value = OLD;
              }
              """
          )
        );
    }

    @Test
    void instanceofDeprecatedType() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              package com.example;
              @Deprecated
              public class Old {
              }
              """
          ),
          //language=java
          java(
            """
              import com.example.Old;
              class A {
                  boolean isOld(Object o) {
                      return o instanceof Old;
                  }
              }
              """
          )
        );
    }

    @Test
    void staticFieldOfDeprecatedClass() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              package com.example;
              @Deprecated
              public class Old {
                  public static final int CONSTANT = 1;
              }
              """
          ),
          //language=java
          java(
            """
              import com.example.Old;
              class A {
                  int value() {
                      return Old.CONSTANT;
                  }
              }
              """
          )
        );
    }

    @Test
    void readingFieldOfDeprecatedTypeIsNotAUse() {
        rewriteRun(
          spec -> {
              assertMeasure(DeprecationCard.Measure.Completed, spec);
              spec.parser(JavaParser.fromJavaVersion().dependsOn(
                //language=java
                """
                  package com.example;
                  @Deprecated
                  public class Old {
                  }
                  """,
                //language=java
                """
                  package com.example;
                  public class Holder {
                      public Old old;
                  }
                  """
              ));
          },
          //language=java
          java(
            """
              import com.example.Holder;
              class A {
                  Object old(Holder holder) {
                      var old = holder.old;
                      return old;
                  }
              }
              """
          )
        );
    }

    @Test
    void deprecatedLocalVariablesAndParametersAreIgnored() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.Completed, spec),
          //language=java
          java(
            """
              class A {
                  int sum(@Deprecated int a) {
                      @Deprecated int b = 1;
                      return a + b;
                  }
              }
              """
          )
        );
    }

    @Test
    void deprecatedPackage() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.DefinesDeprecated, spec),
          //language=java
          java(
            """
              @Deprecated
              package com.example;
              """,
            spec -> spec.path("com/example/package-info.java")
          )
        );
    }

    @Test
    void usesWithinDeprecatedFieldInitializerAndLambdaAreIgnored() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.DefinesDeprecated, spec),
          //language=java
          java(
            """
              import java.util.List;
              class A {
                  @Deprecated
                  static final Integer ONE = new Integer(1);

                  @Deprecated
                  void stopAll(List<Thread> threads) {
                      threads.forEach(t -> t.stop());
                  }
              }
              """
          )
        );
    }

    @Test
    void definitionsAfterUseDoNotDowngrade() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=java
          java(
            """
              class A {
                  void stop(Thread thread) {
                      thread.stop();
                  }
              }
              """
          ),
          //language=java
          java(
            """
              class B {
                  @Deprecated
                  void old() {
                  }
              }
              """
          )
        );
    }

    @Test
    void kotlinCallsDeprecatedMethod() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=kotlin
          kotlin(
            """
              class A {
                  fun stop(thread: Thread) {
                      thread.stop()
                  }
              }
              """
          )
        );
    }

    @Test
    void kotlinDeprecatedFunction() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.DefinesDeprecated, spec),
          //language=kotlin
          kotlin(
            """
              class A {
                  @Deprecated("Use current()")
                  fun old() {
                  }

                  fun current() {
                  }
              }
              """
          )
        );
    }

    @Test
    void groovyCallsDeprecatedMethod() {
        rewriteRun(
          spec -> assertMeasure(DeprecationCard.Measure.UsesDeprecated, spec),
          //language=groovy
          groovy(
            """
              class A {
                  void stop(Thread thread) {
                      thread.stop()
                  }
              }
              """
          )
        );
    }

    @Test
    void scalaIsNotGraded() {
        rewriteRun(
          spec -> spec.afterRecipe(run ->
            assertThat(run.getDataTableRows(UpgradesAndMigrations.class, UpgradesAndMigrations.GROUP)).isEmpty()),
          //language=scala
          scala(
            """
              class A {
                def stop(thread: Thread): Unit = {
                  thread.stop()
                }
              }
              """
          )
        );
    }

    @Test
    void noJavaSources() {
        rewriteRun(
          spec -> spec.afterRecipe(run ->
            assertThat(run.getDataTableRows(UpgradesAndMigrations.class, UpgradesAndMigrations.GROUP)).isEmpty()),
          text("@Deprecated")
        );
    }

    private static void assertMeasure(DeprecationCard.Measure measure, RecipeSpec spec) {
        spec.dataTable(UpgradesAndMigrations.Row.class, rows ->
          assertThat(rows)
            .containsExactly(
              new UpgradesAndMigrations.Row(
                "Deprecations",
                measure.ordinal(),
                measure.getName(),
                null)
            ));
    }
}
