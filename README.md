# athleticaos
Athlete and sports hub

## Requirements
*   **Java 25** (Eclipse Temurin / OpenJDK 25)
*   **Node.js** (for frontend)
*   **Docker** (for database & Testcontainers integration tests)

## JDK Requirement & Running Backend Tests

The backend is built with Spring Boot 3.5 targeting **Java 25**. If the host machine defaults to a different JDK version (for example Java 21), the build and test execution will stop immediately at the Maven enforcer check.

### Symptom of Using the Wrong JDK
If invoked with any JDK other than Java 25:
* **Enforcer Gate**: The `maven-enforcer-plugin` halts the build during the initial phase with:
  ```text
  [ERROR] Rule 0: org.apache.maven.enforcer.rules.version.RequireJavaVersion failed with message:
  [ERROR] Java 25 is required for AthleticaOS backend. Please set JAVA_HOME to JDK 25.
  ```
* **Other JDK Versions**: Any JDK outside the Java 25 range is rejected at the enforcer check before compilation or tests run.

### Developer Test Commands

Always ensure `JAVA_HOME` points to JDK 25 when running Maven commands:

1. **Unit Tests (Default)**
   Excludes Docker-dependent integration tests; suitable for quick local runs and environments without a Docker daemon:
   ```bash
   JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home ./mvnw test
   ```

2. **Integration Tests (Opt-in)**
   Runs integration-tagged tests using Testcontainers (requires Docker daemon running):
   ```bash
   JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home ./mvnw test -Pintegration
   ```
