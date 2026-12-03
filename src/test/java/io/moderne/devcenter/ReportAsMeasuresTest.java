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
import org.openrewrite.test.RecipeSpec;
import org.openrewrite.test.RewriteTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.test.SourceSpecs.text;

class ReportAsMeasuresTest implements RewriteTest {

    private static final String RECIPE = """
      type: specs.openrewrite.org/v1beta/recipe
      name: test.ListCalls
      displayName: List calls
      description: Grade repositories by their `List` calls.
      %s
      recipeList:
        - org.openrewrite.java.search.FindMethods:
            methodPattern: java.util.List add(..)
        - org.openrewrite.java.search.FindMethods:
            methodPattern: java.util.List size()
        - io.moderne.devcenter.ReportAsMeasures:
            cardName: List calls
            measures:
              - Adds
              - Sizes
              - Neither
            filePattern: '**/*.java'
      """;

    @Override
    public void defaults(RecipeSpec spec) {
        spec.recipeFromYaml(RECIPE.formatted(""), "test.ListCalls");
    }

    @Test
    void nothingFound() {
        rewriteRun(
          spec -> assertMeasure("Neither", 2, spec),
          //language=java
          java(
            """
              import java.util.List;
              class A {
                  boolean empty(List<String> list) {
                      return list.isEmpty();
                  }
              }
              """
          )
        );
    }

    @Test
    void secondRecipeFound() {
        rewriteRun(
          spec -> assertMeasure("Sizes", 1, spec),
          //language=java
          java(
            """
              import java.util.List;
              class A {
                  int size(List<String> list) {
                      return list.size();
                  }
              }
              """,
            """
              import java.util.List;
              class A {
                  int size(List<String> list) {
                      return /*~~>*/list.size();
                  }
              }
              """
          )
        );
    }

    @Test
    void firstRecipeOutranksSecondAcrossFiles() {
        rewriteRun(
          spec -> assertMeasure("Adds", 0, spec),
          //language=java
          java(
            """
              import java.util.List;
              class A {
                  int size(List<String> list) {
                      return list.size();
                  }
              }
              """,
            """
              import java.util.List;
              class A {
                  int size(List<String> list) {
                      return /*~~>*/list.size();
                  }
              }
              """
          ),
          //language=java
          java(
            """
              import java.util.List;
              class B {
                  void add(List<String> list) {
                      list.add("b");
                  }
              }
              """,
            """
              import java.util.List;
              class B {
                  void add(List<String> list) {
                      /*~~>*/list.add("b");
                  }
              }
              """
          )
        );
    }

    @Test
    void positionsHoldWithPreconditions() {
        rewriteRun(
          spec -> {
              spec.recipeFromYaml(RECIPE.formatted("""
                preconditions:
                  - org.openrewrite.FindSourceFiles:
                      filePattern: '**/*.java'
                """), "test.ListCalls");
              assertMeasure("Sizes", 1, spec);
          },
          //language=java
          java(
            """
              import java.util.List;
              class A {
                  int size(List<String> list) {
                      return list.size();
                  }
              }
              """,
            """
              import java.util.List;
              class A {
                  int size(List<String> list) {
                      return /*~~>*/list.size();
                  }
              }
              """
          )
        );
    }

    @Test
    void onlyGradesMatchingFiles() {
        rewriteRun(
          spec -> spec.afterRecipe(run ->
            assertThat(run.getDataTableRows(UpgradesAndMigrations.class, UpgradesAndMigrations.GROUP)).isEmpty()),
          text("list.add(1)", spec -> spec.path("notes.txt"))
        );
    }

    @Test
    void needsAtLeastTwoMeasures() {
        assertThat(new ReportAsMeasures("Card", List.of("Only"), null).validate().isValid()).isFalse();
        assertThat(new ReportAsMeasures("Card", List.of("Found", "Not found"), null).validate().isValid()).isTrue();
    }

    private static void assertMeasure(String name, int ordinal, RecipeSpec spec) {
        spec.dataTable(UpgradesAndMigrations.Row.class, rows ->
          assertThat(rows).containsExactly(new UpgradesAndMigrations.Row("List calls", ordinal, name, null)));
    }
}
