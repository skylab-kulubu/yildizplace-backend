# Base images pinned by tag and digest; Dependabot's docker updates move both.
FROM maven:3.10.0-eclipse-temurin-27@sha256:a83dca2f65c72ace081f55a63231adbd6d88741caa4fdc68f7d5c9e450d1070c AS build
WORKDIR /app

COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn -B clean package -DskipTests

# It runs as a non-root user (10001) that owns nothing in the image; the JVM
# and Tomcat write only to /tmp. There is no Temurin image on Alpine 3.25 yet,
# so the build takes the Alpine 3.24 branch's security fixes (busybox, openssl)
# that came after the base image was built.
FROM eclipse-temurin:21.0.13.1_2-jre-alpine-3.24@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
RUN apk upgrade --no-cache \
 && addgroup -S -g 10001 place && adduser -S -D -H -u 10001 -G place -s /sbin/nologin place
WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

USER 10001:10001
# Configuration comes from environment variables; see README.
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
