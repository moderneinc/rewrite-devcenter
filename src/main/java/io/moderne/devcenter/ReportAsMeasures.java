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

import lombok.EqualsAndHashCode;
import lombok.Value;
import org.intellij.lang.annotations.Language;
import org.jspecify.annotations.Nullable;
import org.openrewrite.*;
import org.openrewrite.internal.StringUtils;
import org.openrewrite.marker.RecipesThatMadeChanges;

import java.util.ArrayList;
import java.util.List;

@Value
@EqualsAndHashCode(callSuper = false)
public class ReportAsMeasures extends UpgradeMigrationCard {

    @Option(displayName = "Card name",
            description = "The display name of the DevCenter card.",
            example = "Deprecations")
    String cardName;

    @Option(displayName = "Measures",
            description = "One measure for each recipe listed above this one in the same recipe list, in the same order, " +
                          "followed by the measure for source files in which none of them found anything. " +
                          "A repository gets the first measure that applies to any of its source files.",
            example = "[\"Uses deprecated API\", \"Defines deprecated API\", \"No deprecations\"]")
    List<String> measures;

    @Option(displayName = "File pattern",
            description = "A glob expression for the source files to grade, relative to the repository root. " +
                          "Multiple patterns may be separated by a semicolon `;`. Blank or null grades all source files.",
            example = "**/*.java;**/*.groovy",
            required = false)
    @Nullable
    String filePattern;

    String displayName = "Report as DevCenter measures";

    String description = "Grade each repository by which of the recipes listed above this one in the same recipe list " +
                         "found something in its source files.";

    @Override
    public String getInstanceName() {
        return cardName;
    }

    @Override
    public Validated<Object> validate() {
        return super.validate().and(Validated.test("measures",
                "At least two measures are needed: one for a recipe that finds something, and one for when nothing is found.",
                measures, m -> m != null && m.size() >= 2));
    }

    @Override
    public @Nullable String getFixRecipeId() {
        return null;
    }

    @Override
    public List<DevCenterMeasure> getMeasures() {
        List<DevCenterMeasure> result = new ArrayList<>(measures.size());
        for (int i = 0; i < measures.size(); i++) {
            result.add(new Measure(measures.get(i), i));
        }
        return result;
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return new TreeVisitor<Tree, ExecutionContext>() {
            @Override
            public boolean isAcceptable(SourceFile sourceFile, ExecutionContext ctx) {
                if (StringUtils.isBlank(filePattern)) {
                    return true;
                }
                for (String pattern : filePattern.split(";")) {
                    if (!pattern.trim().isEmpty() && PathUtils.matchesGlob(sourceFile.getSourcePath(), pattern.trim())) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public Tree preVisit(Tree tree, ExecutionContext ctx) {
                stopAfterPreVisit();
                int ordinal = firstSiblingThatChanged(tree);
                upgradesAndMigrations.insertRow(ctx, ReportAsMeasures.this, new Measure(measures.get(ordinal), ordinal), null);
                return tree;
            }
        };
    }

    private int firstSiblingThatChanged(Tree tree) {
        int nothingFound = measures.size() - 1;
        RecipesThatMadeChanges changes = tree.getMarkers().findFirst(RecipesThatMadeChanges.class).orElse(null);
        if (changes == null) {
            return nothingFound;
        }
        int first = nothingFound;
        for (List<Recipe> recipeStack : changes.getRecipes()) {
            for (int i = 0; i < recipeStack.size() - 1; i++) {
                List<Recipe> siblings = recipeStack.get(i).getRecipeList();
                int self = indexOf(siblings, this);
                if (self >= 0) {
                    // Count back from this card, so a precondition bellwether leading the list doesn't shift positions
                    int ordinal = indexOf(siblings, unwrap(recipeStack.get(i + 1))) - (self - nothingFound);
                    if (ordinal >= 0 && ordinal < first) {
                        first = ordinal;
                    }
                    break;
                }
            }
        }
        return first;
    }

    private static int indexOf(List<Recipe> recipes, Recipe recipe) {
        for (int i = 0; i < recipes.size(); i++) {
            if (unwrap(recipes.get(i)) == recipe) {
                return i;
            }
        }
        return -1;
    }

    private static Recipe unwrap(Recipe recipe) {
        Recipe unwrapped = recipe;
        while (unwrapped instanceof Recipe.DelegatingRecipe) {
            unwrapped = ((Recipe.DelegatingRecipe) unwrapped).getDelegate();
        }
        return unwrapped;
    }

    @Value
    public static class Measure implements DevCenterMeasure {
        @Language("markdown")
        String name;

        int ordinal;

        @Override
        public int ordinal() {
            return ordinal;
        }

        @Override
        @Language("markdown")
        public String getDescription() {
            return name;
        }
    }
}
