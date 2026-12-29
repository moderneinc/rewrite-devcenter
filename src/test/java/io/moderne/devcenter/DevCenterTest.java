/*
 * Copyright 2025 the original author or authors.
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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.siegmar.fastcsv.reader.CommentStrategy;
import de.siegmar.fastcsv.reader.CsvReader;
import de.siegmar.fastcsv.reader.NamedCsvRecord;
import io.moderne.devcenter.table.UpgradesAndMigrations;
import org.intellij.lang.annotations.Language;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openrewrite.CsvDataTableStore;
import org.openrewrite.DataTableExecutionContextView;
import org.openrewrite.DocumentExample;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.Recipe;
import org.openrewrite.config.Environment;
import org.openrewrite.config.YamlResourceLoader;
import org.openrewrite.test.RewriteTest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

import static io.moderne.devcenter.JUnitJupiterUpgrade.Measure.JUnit4;
import static io.moderne.devcenter.JavaVersionUpgrade.Measure.Java8Plus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.openrewrite.gradle.Assertions.buildGradle;
import static org.openrewrite.gradle.toolingapi.Assertions.withToolingApi;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.java.Assertions.version;

class DevCenterTest implements RewriteTest {
    private static final String[] OWASP_MEASURES = {
      "Remediate OWASP A01:2021 Broken access control",
      "Remediate OWASP A02:2021 Cryptographic failures",
      "Remediate OWASP A03:2021 Injection",
      "Remediate OWASP A08:2021 Software and data integrity failures"
    };

    Environment environment = Environment.builder()
      .scanRuntimeClasspath("org.openrewrite")
      .scanYamlResources()
      .build();
    Recipe starterDevCenter;
    Recipe starterSecurity;

    @BeforeEach
    void before() {
        starterDevCenter = environment.activateRecipes("io.moderne.devcenter.DevCenterStarter");
        starterSecurity = environment.activateRecipes("io.moderne.devcenter.SecurityStarter");
    }

    @Test
    void isDevCenter() {
        assertThat(DevCenter.isDevCenter(starterDevCenter.getDescriptor())).isTrue();
        assertThat(DevCenter.isDevCenter(starterSecurity.getDescriptor())).isTrue();

        // Since this recipe has options, it cannot be a standalone DevCenter.
        assertThat(DevCenter.isDevCenter(new JavaVersionUpgrade(8, null).getDescriptor())).isFalse();

        // This is the variant that has no fix, but it can stand alone as an upgrade card if desired.
        assertThat(DevCenter.isDevCenter(new JUnitJupiterUpgrade().getDescriptor())).isTrue();

        // While the OwaspTopTen recipe may serve as a fix recipe for a security issues card, and some of its
        // sub-recipes may be reused in the definition of it, the recipe itself is not a DevCenter card.
        assertThat(DevCenter.isDevCenter(environment.activateRecipes("org.openrewrite.java.security.OwaspTopTen").getDescriptor()))
          .isFalse();
    }

    @SuppressWarnings("DataFlowIssue")
    @Test
    void valid() throws Exception {
        var devCenter = new DevCenter(starterDevCenter);
        devCenter.validate();

        assertThat(devCenter.getUpgradesAndMigrations()).hasSize(3);
        assertThat(devCenter.getUpgradesAndMigrations().getFirst().getMeasures().stream())
          .map(DevCenterMeasure::getName)
          .containsExactly("Major", "Minor", "Patch", "Completed");

        assertThat(devCenter.getSecurity()).isNotNull();
        // ZipSlip, ReDoS and SecureTempFileCreation run within OwaspA01/A03/A08, so they are not measures of their own
        assertThat(devCenter.getSecurity().getMeasures().stream())
          .map(DevCenterMeasure::getName)
          .containsExactly(OWASP_MEASURES);
    }

    @Test
    void apacheMavenCardUsesTheSameRecipeForFixes() {
        Recipe apacheMavenDevCenter = environment.activateRecipes("io.moderne.devcenter.ApacheMavenDevCenter");
        assertThat(new DevCenter(apacheMavenDevCenter).getCard("Apache Maven best practices").getFixRecipeId())
          .isEqualTo("io.moderne.devcenter.ApacheMavenBestPractices");
    }

    @Test
    void upgradeDoesntRequireFix() throws Exception {
        //language=yaml
        var recipe = """
          type: specs.openrewrite.org/v1beta/recipe
          name: io.moderne.devcenter.JavaVersionNoFix
          displayName: Starter DevCenter Java version upgrade card
          description: Upgrade Java version
          recipeList:
            - io.moderne.devcenter.JavaVersionUpgrade:
                majorVersion: 21
          """;
        Recipe r = Environment.builder()
          .load(new YamlResourceLoader(new ByteArrayInputStream(recipe.getBytes(StandardCharsets.UTF_8)),
            URI.create("rewrite.yml"), new Properties()))
          .build()
          .activateRecipes("io.moderne.devcenter.JavaVersionNoFix");
        var devCenter = new DevCenter(r);
        devCenter.validate();
    }

    @ParameterizedTest
    @ValueSource(strings = {
      "io.moderne.devcenter.DevCenterAngularStarter",
      "io.moderne.devcenter.DevCenterCSharpStarter",
      "io.moderne.devcenter.DevCenterGoStarter",
      "io.moderne.devcenter.DevCenterNodeStarter",
      "io.moderne.devcenter.DevCenterPythonStarter",
      "io.moderne.devcenter.DevCenterReactStarter"
    })
    void languageDevCentersAreValid(String name) throws Exception {
        Recipe recipe = environment.activateRecipes(name);
        var devCenter = new DevCenter(recipe);
        devCenter.validate();
        assertThat(devCenter.getUpgradesAndMigrations())
          .allSatisfy(card -> assertThat(recipe.getDescription()).contains("**" + card.getName() + "**"));
    }

    @Test
    void classCohesionDevCenterIsValid() throws Exception {
        Recipe recipe = environment.activateRecipes("io.moderne.devcenter.ClassCohesionDevCenter");
        var devCenter = new DevCenter(recipe);
        devCenter.validate();
        assertThat(devCenter.getUpgradesAndMigrations())
          .extracting(DevCenter.Card::getName)
          .contains("Deprecations")
          .allSatisfy(name -> assertThat(recipe.getDescription()).contains("**" + name + "**"));
    }

    @Test
    void validateStandAloneDevCenterRecipe() throws Exception {
        var devCenter = new DevCenter(starterSecurity);
        devCenter.validate();
    }

    @Test
    void getSpecMatchesStarterDevCenter() throws Exception {
        var devCenter = new DevCenter(starterDevCenter);
        JsonNode spec = new ObjectMapper().readTree(devCenter.getSpec());

        assertThat(spec.get("apiVersion").asText()).isEqualTo("v1");

        JsonNode upgrades = spec.get("upgradesAndMigrations");
        assertThat(upgrades.isArray()).isTrue();
        assertThat(upgrades.size()).isEqualTo(3);

        JsonNode firstCard = upgrades.get(0);
        assertThat(firstCard.get("name").asText()).isEqualTo(devCenter.getUpgradesAndMigrations().getFirst().getName());
        var measureNames = new ArrayList<String>();
        firstCard.get("measures").forEach(m -> measureNames.add(m.asText()));
        assertThat(measureNames).containsExactly("Major", "Minor", "Patch", "Completed");

        JsonNode security = spec.get("security");
        assertThat(security.isNull()).isFalse();
        assertThat(security.get("name").asText()).isEqualTo(devCenter.getSecurity().getName());
        var securityMeasures = new ArrayList<String>();
        security.get("measures").forEach(m -> securityMeasures.add(m.asText()));
        assertThat(securityMeasures).containsExactly(OWASP_MEASURES);
    }

    @Test
    void getSpecOmitsSecurityWhenAbsent() throws Exception {
        //language=yaml
        var recipe = """
          type: specs.openrewrite.org/v1beta/recipe
          name: io.moderne.devcenter.JavaOnly
          displayName: Just an upgrade card
          description: Upgrade Java version
          recipeList:
            - io.moderne.devcenter.JavaVersionUpgrade:
                majorVersion: 21
          """;
        Recipe r = Environment.builder()
          .load(new YamlResourceLoader(new ByteArrayInputStream(recipe.getBytes(StandardCharsets.UTF_8)),
            URI.create("rewrite.yml"), new Properties()))
          .build()
          .activateRecipes("io.moderne.devcenter.JavaOnly");

        JsonNode spec = new ObjectMapper().readTree(new DevCenter(r).getSpec());
        assertThat(spec.get("apiVersion").asText()).isEqualTo("v1");
        assertThat(spec.get("upgradesAndMigrations").size()).isOne();
        assertThat(spec.get("security").isNull()).isTrue();
    }

    @Test
    void uniqueCardNames() {
        //language=yaml
        var recipe = """
          type: specs.openrewrite.org/v1beta/recipe
          name: io.moderne.devcenter.DoubleJava21Misconfiguration
          displayName: Starter DevCenter Java version upgrade card
          description: Upgrade Java version
          recipeList:
            - io.moderne.devcenter.JavaVersionUpgrade:
                majorVersion: 21
            - io.moderne.devcenter.JavaVersionUpgrade:
                majorVersion: 21
          """;
        Recipe r = Environment.builder()
          .load(new YamlResourceLoader(new ByteArrayInputStream(recipe.getBytes(StandardCharsets.UTF_8)),
            URI.create("rewrite.yml"), new Properties()))
          .build()
          .activateRecipes("io.moderne.devcenter.DoubleJava21Misconfiguration");
        var devCenter = new DevCenter(r);
        assertThatThrownBy(devCenter::validate).isInstanceOf(DevCenterValidationException.class)
          .hasMessageContaining("Card names must be unique. The name 'Move to Java 21' is included multiple times.");
    }

    @Test
    void noCards() {
        var devCenter = new DevCenter(Recipe.builder("No cards", "A DevCenter with no cards.")
          .build("io.moderne.devcenter.DevCenterNoCards"));

        assertThatThrownBy(devCenter::validate)
          .isInstanceOf(DevCenterValidationException.class)
          .hasMessageContaining("No recipes included that provide upgrades and migrations or security advice.");
    }

    @Test
    void twoUpgradeCardsFromOneRepository() {
        rewriteRun(
          spec -> spec.recipe(starterDevCenter)
            .dataTable(UpgradesAndMigrations.Row.class, rows ->
              assertThat(rows).containsExactlyInAnyOrder(
                new UpgradesAndMigrations.Row(
                  "Move to Java 25", Java8Plus.ordinal(), Java8Plus.getName(), "8"),
                new UpgradesAndMigrations.Row("Move to JUnit 6",
                  JUnit4.ordinal(), "JUnit 4", "JUnit 4")
              )),
          version(
            //language=java
            java(
              """
                public class MyTest {
                    @org.junit.Test
                    public void mine() {}
                }
                """
            ),
            8
          )
        );
    }

    @MethodSource("recipesFromIsolatedClassLoader")
    @ParameterizedTest(name = "{0}")
    void recipeFromDifferentClassLoaderIdentifiesCards(String type, Recipe recipe) throws Exception {
        // Create DevCenter instance and verify it correctly identifies the card
        // This test will fail with the current instanceof-based implementation,
        // demonstrating that the reflection-based approach is needed
        var devCenter = new DevCenter(recipe);
        devCenter.validate();
    }

    private static Stream<Arguments> recipesFromIsolatedClassLoader() throws ReflectiveOperationException {
        ClassLoader isolatedClassLoader = new ClassLoader("isolated", null) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                // Load io.moderne.devcenter classes (including UpgradeMigrationCard) in this classloader
                // to ensure they are different from the ones in the test classloader
                if (name.startsWith("io.moderne.devcenter.") &&
                  !name.startsWith("io.moderne.devcenter.DevCenter")) {
                    // Get the resource path for the class
                    String resourcePath = name.replace('.', '/') + ".class";
                    try (var inputStream = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
                        if (inputStream != null) {
                            byte[] classData = inputStream.readAllBytes();
                            return defineClass(name, classData, 0, classData.length);
                        }
                    } catch (Exception e) {
                        throw new ClassNotFoundException("Failed to load " + name, e);
                    }
                }
                // Delegate all other classes to the system classloader
                return ClassLoader.getSystemClassLoader().loadClass(name);
            }
        };

        var recipeClass = isolatedClassLoader.loadClass("io.moderne.devcenter.JavaVersionUpgrade");
        var recipe = (Recipe) recipeClass.getConstructor(int.class, String.class)
          .newInstance(21, "org.openrewrite.java.migrate.Java21");

        return Stream.of(
          Arguments.of("Imperative recipe", recipe),
          Arguments.of("Declarative recipe", new Recipe() {
              @Override
              public String getDisplayName() {
                  return "Parent loaded";
              }

              @Override
              public String getDescription() {
                  return "Simulates `DeclarativeRecipe`, which is parent loaded and contains " +
                    "child loaded sub-recipes.";
              }

              @Override
              public List<Recipe> getRecipeList() {
                  return List.of(recipe);
              }
          })
        );
    }

    @Test
    void libraryUpgradeUnderCsvDataTableStore(@TempDir Path tempDir) throws Exception {
        Path csvDir = tempDir.resolve("datatables");
        Files.createDirectories(csvDir);
        var store = new CsvDataTableStore(csvDir);
        var ctx = new InMemoryExecutionContext();
        DataTableExecutionContextView.view(ctx).setDataTableStore(store);

        @Language("yaml") var recipe = """
          type: specs.openrewrite.org/v1beta/recipe
          name: io.moderne.devcenter.SpringBoot4Card
          displayName: Move to Spring Boot 4.0
          description: Spring Boot 4.0 upgrade card.
          recipeList:
            - io.moderne.devcenter.LibraryUpgrade:
                cardName: Move to Spring Boot 4.0
                groupIdPattern: org.springframework.boot
                artifactIdPattern: '*'
                version: 4.0.0
                upgradeRecipe: io.moderne.java.spring.boot4.UpgradeSpringBoot_4_0
          """;
        rewriteRun(
          spec ->
            spec.recipeFromYaml(recipe, "io.moderne.devcenter.SpringBoot4Card")
              .executionContext(ctx)
              .beforeRecipe(withToolingApi()),
          //language=Groovy
          buildGradle(
            """
              plugins {
                  id "java"
              }
              repositories {
                  mavenCentral()
              }
              dependencies {
                  implementation "org.springframework.boot:spring-boot-starter:3.1.2"
              }
              """
          )
        );
        store.close();

        Path upgradesCsv = findCsv(csvDir, "io.moderne.devcenter.table.UpgradesAndMigrations");
        assertThat(readCsvRows(upgradesCsv))
          .singleElement()
          .satisfies(row -> {
              assertThat(row.getField("card")).isEqualTo("Move to Spring Boot 4.0");
              assertThat(row.getField("value")).isEqualTo("Major");
              assertThat(row.getField("currentMinimumVersion")).isEqualTo("3.1.2");
          });
    }

    private static List<NamedCsvRecord> readCsvRows(Path csv) throws IOException {
        try (var reader = CsvReader.builder()
                .commentCharacter('#')
                .commentStrategy(CommentStrategy.SKIP)
                .ofNamedCsvRecord(csv)) {
            return reader.stream().toList();
        }
    }

    private static Path findCsv(Path dir, String namePrefix) throws IOException {
        try (var files = Files.list(dir)) {
            return files
              .filter(p -> p.getFileName().toString().startsWith(namePrefix))
              .findFirst()
              .orElseThrow(() -> new AssertionError(
                "No CSV starting with '" + namePrefix + "' in " + dir));
        }
    }

    @DocumentExample
    @Test
    void devcenterWithMultipleLibraryUpgradeRecipesHasCorrectData() {
        @Language("yaml") var recipe = """
          type: specs.openrewrite.org/v1beta/recipe
          name: io.moderne.devcenter.TwoLibraryUpgrades
          displayName: Starter DevCenter library version upgrade card
          description: Upgrade library versions.
          recipeList:
            - io.moderne.devcenter.LibraryUpgrade:
                cardName: Move to Spring Boot 4.0
                groupIdPattern: org.springframework.boot
                artifactIdPattern: '*'
                version: 3.5.0
                upgradeRecipe: io.moderne.java.spring.boot3.UpgradeSpringBoot_3_5
            - io.moderne.devcenter.LibraryUpgrade:
                cardName: Move to commons collections 3.2.2
                groupIdPattern: commons-collections
                artifactIdPattern: commons-collections
                version: 3.2.2
          """;
        rewriteRun(
          spec ->
            spec.recipeFromYaml(recipe, "io.moderne.devcenter.TwoLibraryUpgrades")
              .beforeRecipe(withToolingApi())
              .afterRecipe(after -> assertThat(after.<UpgradesAndMigrations.Row>getDataTableRows(UpgradesAndMigrations.class, "io.moderne.devcenter.upgradesAndMigrations"))
                .extracting("card", "ordinal", "value", "currentMinimumVersion")
                .containsExactly(
                  tuple("Move to Spring Boot 4.0", 0, "Major", "2.7.18"),
                  tuple("Move to commons collections 3.2.2", 0, "Major", "2.0")
                )),
          //language=Groovy
          buildGradle(
            """
              plugins {
                  id "java"
                  id 'org.springframework.boot' version '2.7.18'
                  id 'io.spring.dependency-management' version '1.1.7'
              }
              repositories {
                  mavenCentral()
              }
              dependencies {
                  implementation "org.springframework.boot:spring-boot-starter-web"
                  implementation "commons-collections:commons-collections:2.0"
              }
              """
          )
        );
    }
}
