FROM eclipse-temurin:17-jre-jammy

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl fontconfig fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*

ENV CATALINA_HOME=/opt/tomcat \
    CATALINA_BASE=/opt/tomcat \
    JAVA_OPTS="-Djava.awt.headless=true -Xms64m -Xmx768m"

COPY tomcat/ /opt/tomcat/
COPY entrypoint.sh pdf-as-web.properties /opt/demo/

# Gradle can assemble this context on Windows, where executable bits are absent.
RUN chmod +x /opt/tomcat/bin/*.sh /opt/demo/entrypoint.sh

WORKDIR /opt/tomcat
ENTRYPOINT ["/opt/demo/entrypoint.sh"]
