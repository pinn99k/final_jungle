FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

# 소스만 바뀌면 이 단계의 캐시를 다시 쓴다. 여기서 실패해도 아래 bootJar가 의존성을 다시 받는다.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon || true

COPY src ./src
RUN ./gradlew bootJar -x test --no-daemon

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

COPY --from=builder /app/build/libs/*.jar app.jar

EXPOSE 8080 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
