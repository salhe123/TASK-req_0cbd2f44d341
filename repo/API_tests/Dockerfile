FROM maven:3.9-eclipse-temurin-17
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -q dependency:go-offline || true
COPY src ./src
CMD ["mvn", "-B", "test"]
