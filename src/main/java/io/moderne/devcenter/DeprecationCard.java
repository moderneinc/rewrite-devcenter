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
import org.openrewrite.csharp.tree.Cs;
import org.openrewrite.golang.tree.Go;
import org.openrewrite.java.JavaIsoVisitor;
import org.openrewrite.java.service.AnnotationService;
import org.openrewrite.java.tree.*;
import org.openrewrite.javascript.tree.JS;
import org.openrewrite.python.tree.Py;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public class DeprecationCard extends UpgradeMigrationCard {
    @Getter
    final String displayName = "Deprecations";

    @Getter
    final String description = "Find whether a repository uses deprecated classes, methods, or fields, " +
            "or only declares deprecated API of its own.";

    @Override
    public String getInstanceName() {
        return displayName;
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return new TreeVisitor<Tree, ExecutionContext>() {
            @Override
            public boolean isAcceptable(SourceFile sourceFile, ExecutionContext ctx) {
                return sourceFile instanceof JavaSourceFile &&
                       !(sourceFile instanceof JS.CompilationUnit || sourceFile instanceof Py.CompilationUnit ||
                         sourceFile instanceof Cs.CompilationUnit || sourceFile instanceof Go.CompilationUnit);
            }

            @Override
            public Tree preVisit(Tree tree, ExecutionContext ctx) {
                stopAfterPreVisit();
                if (upgradesAndMigrations.bestOrdinal(ctx, getInstanceName()) > Measure.UsesDeprecated.ordinal()) {
                    upgradesAndMigrations.insertRow(ctx, DeprecationCard.this, measure((JavaSourceFile) tree), null);
                }
                return tree;
            }
        };
    }

    private static Measure measure(JavaSourceFile cu) {
        if (!mayReferenceDeprecations(cu)) {
            return Measure.Completed;
        }
        return new FindDeprecations().reduce(cu, new AtomicReference<>(Measure.Completed)).get();
    }

    private static boolean mayReferenceDeprecations(JavaSourceFile cu) {
        for (JavaType type : cu.getTypesInUse().getTypesInUse()) {
            if (isDeprecatedAnnotationType(type) || isDeprecated(type)) {
                return true;
            }
        }
        for (JavaType.Method method : cu.getTypesInUse().getUsedMethods()) {
            if (isDeprecated(method)) {
                return true;
            }
        }
        for (JavaType.Variable variable : cu.getTypesInUse().getVariables()) {
            if (isDeprecated(variable)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDeprecated(@Nullable JavaType type) {
        List<JavaType.FullyQualified> annotations;
        if (type instanceof JavaType.Method) {
            annotations = ((JavaType.Method) type).getAnnotations();
        } else if (type instanceof JavaType.Variable) {
            annotations = ((JavaType.Variable) type).getAnnotations();
        } else if (type instanceof JavaType.FullyQualified) {
            annotations = ((JavaType.FullyQualified) type).getAnnotations();
        } else {
            return false;
        }
        for (JavaType.FullyQualified annotation : annotations) {
            if (isDeprecatedAnnotationType(annotation)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDeprecatedAnnotationType(@Nullable JavaType type) {
        return TypeUtils.isOfClassType(type, "java.lang.Deprecated") || TypeUtils.isOfClassType(type, "kotlin.Deprecated");
    }

    private static boolean isLocalVariableOrParameter(JavaType.@Nullable Variable variable) {
        return variable != null && variable.getOwner() instanceof JavaType.Method;
    }

    private static class FindDeprecations extends JavaIsoVisitor<AtomicReference<Measure>> {
        @Override
        public @Nullable J preVisit(J tree, AtomicReference<Measure> found) {
            if (found.get() == Measure.UsesDeprecated) {
                stopAfterPreVisit();
            } else if (isDeprecatedDeclaration(tree)) {
                if (!isLocalVariablesOrParameters(tree)) {
                    found.compareAndSet(Measure.Completed, Measure.DefinesDeprecated);
                }
                stopAfterPreVisit();
            }
            return tree;
        }

        @Override
        public J.Import visitImport(J.Import anImport, AtomicReference<Measure> found) {
            return anImport;
        }

        @Override
        public J.MethodInvocation visitMethodInvocation(J.MethodInvocation method, AtomicReference<Measure> found) {
            recordUseOf(method.getMethodType(), found);
            return super.visitMethodInvocation(method, found);
        }

        @Override
        public J.NewClass visitNewClass(J.NewClass newClass, AtomicReference<Measure> found) {
            recordUseOf(newClass.getConstructorType(), found);
            return super.visitNewClass(newClass, found);
        }

        @Override
        public J.MemberReference visitMemberReference(J.MemberReference memberRef, AtomicReference<Measure> found) {
            recordUseOf(memberRef.getMethodType(), found);
            recordUseOf(memberRef.getVariableType(), found);
            return super.visitMemberReference(memberRef, found);
        }

        @Override
        public J.Identifier visitIdentifier(J.Identifier identifier, AtomicReference<Measure> found) {
            JavaType.Variable fieldType = identifier.getFieldType();
            if (fieldType != null) {
                if (!isLocalVariableOrParameter(fieldType)) {
                    recordUseOf(fieldType, found);
                }
            } else {
                JavaType.FullyQualified type = TypeUtils.asFullyQualified(identifier.getType());
                if (isDeprecated(type) && isNameOf(identifier, type)) {
                    found.set(Measure.UsesDeprecated);
                }
            }
            return super.visitIdentifier(identifier, found);
        }

        private static void recordUseOf(@Nullable JavaType type, AtomicReference<Measure> found) {
            if (isDeprecated(type)) {
                found.set(Measure.UsesDeprecated);
            }
        }

        private static boolean isNameOf(J.Identifier identifier, JavaType.FullyQualified type) {
            String className = type.getClassName();
            return identifier.getSimpleName().equals(className.substring(className.lastIndexOf('.') + 1));
        }

        private boolean isDeprecatedDeclaration(J tree) {
            List<J.Annotation> annotations;
            if (tree instanceof J.EnumValue) {
                annotations = ((J.EnumValue) tree).getAnnotations();
            } else if (tree instanceof J.ClassDeclaration || tree instanceof J.MethodDeclaration ||
                       tree instanceof J.VariableDeclarations || tree instanceof J.Package) {
                annotations = service(AnnotationService.class).getAllAnnotations(getCursor());
            } else {
                return false;
            }
            for (J.Annotation annotation : annotations) {
                if (isDeprecatedAnnotationType(annotation.getType())) {
                    return true;
                }
            }
            return false;
        }

        private static boolean isLocalVariablesOrParameters(J tree) {
            if (!(tree instanceof J.VariableDeclarations)) {
                return false;
            }
            for (J.VariableDeclarations.NamedVariable variable : ((J.VariableDeclarations) tree).getVariables()) {
                if (!isLocalVariableOrParameter(variable.getVariableType())) {
                    return false;
                }
            }
            return true;
        }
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
