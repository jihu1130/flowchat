# FlowChat 실행 이미지
# 1단계(build): JDK로 실행용 jar 만들기 / 2단계(run): JRE만 담은 작은 이미지에서 실행
# 빌드: docker build -t flowchat .   (보통은 docker compose up --build 로 MySQL과 함께 실행)

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src

# 의존성 내려받기를 먼저 해 두면, 소스만 바뀔 때는 이 단계가 캐시돼 빌드가 빨라짐
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon > /dev/null

COPY src ./src
# 테스트는 CI에서 따로 실행하므로 이미지 빌드에서는 생략
RUN ./gradlew bootJar --no-daemon -x test \
    && cp "$(ls build/libs/*.jar | grep -v -- '-plain' | head -n 1)" /src/app.jar


FROM eclipse-temurin:21-jre
WORKDIR /app

# root가 아닌 전용 사용자로 실행 (업로드 폴더만 쓰기 가능)
RUN groupadd --system flowchat && useradd --system --gid flowchat --home /app flowchat \
    && mkdir -p /app/uploads && chown flowchat:flowchat /app/uploads
COPY --from=build /src/app.jar /app/app.jar

USER flowchat
ENV APP_UPLOAD_DIR=/app/uploads \
    TZ=Asia/Seoul \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
VOLUME /app/uploads
EXPOSE 8888

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
