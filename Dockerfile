# syntax=docker/dockerfile:1

FROM eclipse-temurin:25.0.5_8-jdk-noble AS builder
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
COPY coverage-report/pom.xml coverage-report/
COPY template-app/pom.xml template-app/
COPY template-platform/pom.xml template-platform/
COPY tools/generator/pom.xml tools/generator/
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -pl template-app -am dependency:go-offline -DexcludeGroupIds=tech.xingyunqi.template
COPY template-platform/ template-platform/
COPY template-app/ template-app/
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -pl template-app -am -DskipTests -Dcheckstyle.skip -Djacoco.skip package \
    && mkdir -p /out && cp template-app/target/template-app-*.jar /out/app.jar
COPY docker/HealthProbe.java /tmp/probe/
RUN javac --release 25 -d /out/probe /tmp/probe/HealthProbe.java

FROM eclipse-temurin:25.0.5_8-jre-noble AS extract
WORKDIR /extract
COPY --from=builder /out/app.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination layers

FROM eclipse-temurin:25.0.5_8-jdk-noble AS development
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --home-dir /app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=extract /extract/layers/dependencies/ ./
COPY --from=extract /extract/layers/spring-boot-loader/ ./
COPY --from=extract /extract/layers/snapshot-dependencies/ ./
COPY --from=extract --chown=app:app /extract/layers/application/ ./
COPY --from=builder /out/probe/ probe/
RUN install -d -o app -g app /app/files
ENV APP_PORT=3000
EXPOSE 3000
USER 10001:10001
ENTRYPOINT ["java", "-Duser.timezone=UTC", "org.springframework.boot.loader.launch.JarLauncher"]

FROM eclipse-temurin:25.0.5_8-jre-noble AS production
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --home-dir /app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=extract /extract/layers/dependencies/ ./
COPY --from=extract /extract/layers/spring-boot-loader/ ./
COPY --from=extract /extract/layers/snapshot-dependencies/ ./
COPY --from=extract /extract/layers/application/ ./
COPY --from=builder /out/probe/ probe/
RUN install -d -o app -g app /app/files
ENV APP_PORT=3000
EXPOSE 3000
USER 10001:10001
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-XX:+UseZGC", "-Duser.timezone=UTC", "org.springframework.boot.loader.launch.JarLauncher"]
