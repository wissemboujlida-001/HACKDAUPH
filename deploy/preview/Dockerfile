FROM maven:3.9-eclipse-temurin-17 AS web
WORKDIR /build
COPY frontend/pom.xml .
COPY frontend/src/main src/main/
RUN mvn --batch-mode --no-transfer-progress -Dmaven.test.skip=true package

FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends \
      apache2-utils bash ca-certificates nginx-light openjdk-17-jre-headless \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --create-home --uid 1000 --shell /bin/bash nutq
WORKDIR /opt/nutq
COPY --from=web /build/target/nutq-web-*.jar nutq.jar
COPY deploy/preview/nginx.conf nginx.conf
COPY --chmod=0555 deploy/preview/start.sh start.sh
USER nutq
ENV HOME=/home/nutq
EXPOSE 10000
CMD ["/opt/nutq/start.sh"]
