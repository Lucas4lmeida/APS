# Compila o jar com o Maven Wrapper do projeto e roda só com o JRE.
# O CSV do seed de desenvolvimento fica em docs/exemplos (ver pom.xml); o compose passa essa
# pasta como o contexto extra "exemplos".
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app/backend
COPY --from=exemplos modelo-fluxo.csv /app/docs/exemplos/
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -q dependency:go-offline
COPY src src
RUN ./mvnw -q -DskipTests package && cp target/*.jar app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/backend/app.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
