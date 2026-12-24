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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.openrewrite.DocumentExample;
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
          spec -> assertMeasure("No deprecations", 2, spec),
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

    @DocumentExample
    @Test
    void callsDeprecatedMethod() {
        rewriteRun(
          spec -> assertMeasure("Uses deprecated API", 0, spec),
          //language=java
          java(
            """
              class A {
                  void stop(Thread thread) {
                      thread.stop();
                  }
              }
              """,
            """
              class A {
                  void stop(Thread thread) {
                      /*~~>*/thread.stop();
                  }
              }
              """
          )
        );
    }

    @Test
    void declaresDeprecatedField() {
        rewriteRun(
          spec -> assertMeasure("Defines deprecated API", 1, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  static final int OLD = 1;
              }
              """,
            """
              class A {
                  /*~~>*/@Deprecated
                  static final int OLD = 1;
              }
              """
          )
        );
    }

    @Test
    void usesWithinDeprecatedCodeAreIgnored() {
        rewriteRun(
          spec -> assertMeasure("Defines deprecated API", 1, spec),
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
              """,
            """
              class A {
                  /*~~>*/@Deprecated
                  void old() {
                  }

                  /*~~>*/@Deprecated
                  void older(Thread thread) {
                      old();
                      thread.stop();
                  }
              }
              """
          )
        );
    }

    @Test
    void declarationsAreNotSearchedOnceAFileUsesDeprecatedApi() {
        rewriteRun(
          spec -> assertMeasure("Uses deprecated API", 0, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  void old() {
                  }

                  void stop(Thread thread) {
                      thread.stop();
                  }
              }
              """,
            """
              class A {
                  @Deprecated
                  void old() {
                  }

                  void stop(Thread thread) {
                      /*~~>*/thread.stop();
                  }
              }
              """
          )
        );
    }

    @Test
    void useInOneFileOutranksDeclarationInAnother() {
        rewriteRun(
          spec -> assertMeasure("Uses deprecated API", 0, spec),
          //language=java
          java(
            """
              class A {
                  @Deprecated
                  void old() {
                  }
              }
              """,
            """
              class A {
                  /*~~>*/@Deprecated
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
              """,
            """
              class B {
                  void stop(Thread thread) {
                      /*~~>*/thread.stop();
                  }
              }
              """
          )
        );
    }

    @Test
    void groovyCallsDeprecatedMethod() {
        rewriteRun(
          spec -> assertMeasure("Uses deprecated API", 0, spec),
          //language=groovy
          groovy(
            """
              class A {
                  void stop(Thread thread) {
                      thread.stop()
                  }
              }
              """,
            """
              class A {
                  void stop(Thread thread) {
                      /*~~>*/thread.stop()
                  }
              }
              """
          )
        );
    }

    @Test
    void kotlinCallsDeprecatedMethod() {
        rewriteRun(
          spec -> assertMeasure("Uses deprecated API", 0, spec),
          //language=kotlin
          kotlin(
            """
              class A {
                  fun stop(thread: Thread) {
                      thread.stop()
                  }
              }
              """,
            """
              class A {
                  fun stop(thread: Thread) {
                      /*~~>*/thread.stop()
                  }
              }
              """
          )
        );
    }

    @Test
    void kotlinDeclaresDeprecatedFunction() {
        rewriteRun(
          spec -> assertMeasure("Defines deprecated API", 1, spec),
          //language=kotlin
          kotlin(
            """
              class A {
                  @Deprecated("Use current()")
                  fun old() {
                  }
              }
              """,
            """
              class A {
                  /*~~>*/@Deprecated("Use current()")
                  fun old() {
                  }
              }
              """
          )
        );
    }

    @Nested
    class NotGraded {
        @Test
        void scalaSources() {
            rewriteRun(
              DeprecationCardTest::assertNoRows,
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
        void nonJvmSources() {
            rewriteRun(
              DeprecationCardTest::assertNoRows,
              text("@Deprecated")
            );
        }
    }

    private static void assertMeasure(String name, int ordinal, RecipeSpec spec) {
        spec.dataTable(UpgradesAndMigrations.Row.class, rows ->
          assertThat(rows).containsExactly(new UpgradesAndMigrations.Row("Deprecations", ordinal, name, null)));
    }

    private static void assertNoRows(RecipeSpec spec) {
        spec.afterRecipe(run ->
          assertThat(run.getDataTableRows(UpgradesAndMigrations.class, UpgradesAndMigrations.GROUP)).isEmpty());
    }
}
