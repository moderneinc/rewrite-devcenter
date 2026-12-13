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

import io.moderne.devcenter.internal.IsMavenProject;
import io.moderne.devcenter.internal.ResolvedDependencyVersions;
import lombok.EqualsAndHashCode;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import org.openrewrite.*;
import org.openrewrite.gradle.IsBuildGradle;

import java.util.Arrays;
import java.util.List;

@Value
@EqualsAndHashCode(callSuper = false)
public class LibraryUpgrade extends UpgradeMigrationCard {
    @Option(displayName = "Card name",
            description = "The display name of the DevCenter card.",
            example = "Move to Spring Boot 4.0")
    String cardName;

    @Option(displayName = "Group pattern",
            description = "Group glob pattern used to match dependencies.",
            example = "com.fasterxml.jackson.module")
    String groupIdPattern;

    @Option(displayName = "Artifact pattern",
            description = "Artifact glob pattern used to match dependencies.",
            example = "jackson-module-*")
    String artifactIdPattern;

    @Option(displayName = "Target version",
            description = "The target version of the upgrade. " +
                          "Specify the version out to the desired patch version.",
            example = "3.4.1")
    String version;

    @Option(displayName = "Upgrade recipe",
            description = "The recipe to use to upgrade.",
            required = false,
            example = "io.moderne.java.spring.boot3.UpgradeSpringBoot_3_5")
    @Nullable
    String upgradeRecipe;

    String displayName = "Library upgrade";

    @Override
    public String getInstanceName() {
        return getCardName();
    }

    String description = "Determine the current state of a repository relative to a desired library upgrade.";

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return Preconditions.check(Preconditions.or(new IsBuildGradle<>(), new IsMavenProject<>()), new TreeVisitor<Tree, ExecutionContext>() {
            @Override
            public Tree preVisit(Tree tree, ExecutionContext ctx) {
                stopAfterPreVisit();
                if (!(tree instanceof SourceFile)) {
                    return tree;
                }
                List<String> versions = ResolvedDependencyVersions.findVersions((SourceFile) tree, groupIdPattern, artifactIdPattern, ctx);
                if (!versions.isEmpty()) {
                    SemverRowBuilder rowBuilder = new SemverRowBuilder(cardName, version);
                    for (String found : versions) {
                        upgradesAndMigrations.insertRow(ctx, rowBuilder.getRow(found));
                    }
                }
                return tree;
            }
        });
    }

    @Override
    public @Nullable String getFixRecipeId() {
        return upgradeRecipe;
    }

    @Override
    public List<DevCenterMeasure> getMeasures() {
        return Arrays.asList(SemverMeasure.values());
    }
}
