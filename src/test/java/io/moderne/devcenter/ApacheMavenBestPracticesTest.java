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

import org.junit.jupiter.api.Test;
import org.openrewrite.marker.GitProvenance;
import org.openrewrite.test.RewriteTest;

import static java.util.Collections.emptyList;
import static org.openrewrite.Tree.randomId;
import static org.openrewrite.maven.Assertions.pomXml;

class ApacheMavenBestPracticesTest implements RewriteTest {

    @Test
    void preservesApacheReleaseScmWhenScannedFromGitHub() {
        rewriteRun(
          spec -> spec.recipeFromResources("io.moderne.devcenter.ApacheMavenBestPractices"),
          pomXml(
            """
              <project>
                <modelVersion>4.0.0</modelVersion>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-verifier-plugin</artifactId>
                <version>1</version>
                <scm>
                  <connection>scm:git:https://gitbox.apache.org/repos/asf/maven-verifier-plugin.git</connection>
                  <developerConnection>scm:git:https://gitbox.apache.org/repos/asf/maven-verifier-plugin.git</developerConnection>
                  <tag>HEAD</tag>
                  <url>https://github.com/apache/maven-verifier-plugin/tree/${project.scm.tag}</url>
                </scm>
              </project>
              """,
            spec -> spec.markers(new GitProvenance(randomId(), "https://github.com/apache/maven-verifier-plugin.git",
              "master", "123", null, null, emptyList()))
          )
        );
    }
}
