FROM eclipse-temurin:21-jre@sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b

ARG OCI_SOURCE="local"
ARG OCI_REVISION="unknown"
ARG OCI_CREATED="unknown"
LABEL org.opencontainers.image.title="reporting-service" \
      org.opencontainers.image.source="${OCI_SOURCE}" \
      org.opencontainers.image.revision="${OCI_REVISION}" \
      org.opencontainers.image.created="${OCI_CREATED}"

WORKDIR /app
COPY target/reporting-service.jar /app/reporting-service.jar

USER 10001:10001
EXPOSE 8093

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/reporting-service.jar"]
