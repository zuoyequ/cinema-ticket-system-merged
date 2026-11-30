# ========== 构建阶段：使用 Maven 镜像编译打包 ==========
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# 使用阿里云 Maven 镜像，避免容器内访问 Maven Central 过慢导致构建失败
COPY docker/maven-settings.xml /root/.m2/settings.xml

# 只下载实际打包依赖，构建重试时复用 Maven 缓存
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,id=cinema-maven,target=/root/.m2/repository,sharing=locked mvn -B -q -DskipTests package

# 独立验证目标：docker build --target tests -t cinema-backend-tests ./backend
FROM build AS tests
RUN --mount=type=cache,id=cinema-maven,target=/root/.m2/repository,sharing=locked mvn -B -q test

# ========== 运行阶段：只保留 JRE 和可执行 jar ==========
FROM eclipse-temurin:17-jre
WORKDIR /app
ENV TZ=Asia/Shanghai

COPY --from=build /build/target/fuwuwaibao-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
