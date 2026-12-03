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

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.intellij.lang.annotations.Language;
import org.jspecify.annotations.Nullable;
import org.openrewrite.*;
import org.openrewrite.groovy.tree.G;
import org.openrewrite.java.search.FindAnnotations;
import org.openrewrite.java.search.FindDeprecatedUses;
import org.openrewrite.java.tree.J;
import org.openrewrite.kotlin.tree.K;

import java.util.Arrays;
import java.util.List;

public class DeprecationCard extends UpgradeMigrationCard {
    private static final List<Recipe> FIND_DEPRECATED_USES = new FindDeprecatedUses(null, null, true).getRecipeList();
    private static final Recipe FIND_DEPRECATED_DECLARATIONS = new FindAnnotations("@*..Deprecated", null);

    @Getter
    final String displayName = "Deprecations";

    @Getter
    final String description = "Find whether a repository uses deprecated classes, methods, or fields outside of " +
            "deprecated code, or only declares deprecated API of its own. Each use and declaration is marked as a search result.";

    @Override
    public String getInstanceName() {
        return displayName;
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return new TreeVisitor<Tree, ExecutionContext>() {
            @Override
            public boolean isAcceptable(SourceFile sourceFile, ExecutionContext ctx) {
                // Not Scala, whose method types lack annotations, so uses of deprecated API would go unnoticed
                return sourceFile instanceof J.CompilationUnit ||
                       sourceFile instanceof K.CompilationUnit ||
                       sourceFile instanceof G.CompilationUnit;
            }

            @Override
            public @Nullable Tree preVisit(Tree tree, ExecutionContext ctx) {
                stopAfterPreVisit();
                if (ctx.getCycle() > 1) {
                    // The first cycle's markers make the searches change nothing, which would read as nothing found
                    return tree;
                }
                Tree marked = tree;
                for (Recipe findUses : FIND_DEPRECATED_USES) {
                    marked = findUses.getVisitor().visit(marked, ctx);
                }
                if (marked != tree) {
                    upgradesAndMigrations.insertRow(ctx, DeprecationCard.this, Measure.UsesDeprecated, null);
                    return marked;
                }

                marked = FIND_DEPRECATED_DECLARATIONS.getVisitor().visit(tree, ctx);
                upgradesAndMigrations.insertRow(ctx, DeprecationCard.this,
                        marked != tree ? Measure.DefinesDeprecated : Measure.Completed, null);
                return marked;
            }
        };
    }

    @Override
    public List<DevCenterMeasure> getMeasures() {
        return Arrays.asList(Measure.values());
    }

    @Override
    public @Nullable String getFixRecipeId() {
        return null;
    }

    @RequiredArgsConstructor
    @Getter
    public enum Measure implements DevCenterMeasure {
        UsesDeprecated("Uses deprecated API", "Calls or references deprecated classes, methods, or fields outside of deprecated code."),
        DefinesDeprecated("Defines deprecated API", "Declares deprecated classes, methods, or fields, but uses none outside of deprecated code."),
        Completed("No deprecations", "Neither uses nor declares deprecated classes, methods, or fields.");

        private final @Language("markdown") String name;

        private final @Language("markdown") String description;
    }
}
