ARG BASE_IMAGE=eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70

FROM ${BASE_IMAGE} AS layers
WORKDIR /layers
COPY target/LMSLibraryProcess-*.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination /layers/extracted

FROM ${BASE_IMAGE}
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=layers /layers/extracted/dependencies/ ./
COPY --from=layers /layers/extracted/spring-boot-loader/ ./
COPY --from=layers /layers/extracted/snapshot-dependencies/ ./
COPY --from=layers /layers/extracted/application/ ./
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health | grep -q '"status":"UP"' || exit 1

ARG GIT_COMMIT=unknown
ARG BUILD_DATE=unknown
LABEL org.opencontainers.image.title="lms-library-process" \
      org.opencontainers.image.source="https://github.com/DiogoMotaCarvalho/arqsoft-lms-2026" \
      org.opencontainers.image.revision="${GIT_COMMIT}" \
      org.opencontainers.image.created="${BUILD_DATE}"

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.PropertiesLauncher"]
