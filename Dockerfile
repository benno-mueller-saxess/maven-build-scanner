FROM eclipse-temurin:21-jre
COPY target/*-jar-with-dependencies.jar server.jar
EXPOSE 3000
ENTRYPOINT ["java", "-jar", "server.jar"]
