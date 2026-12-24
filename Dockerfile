# ---------- Stage 1: build the jar ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Copy only what Maven needs to download dependencies, so this layer is cached
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B dependency:go-offline

# Now copy the code and build (tests already run in your normal workflow)
COPY src/ src/
RUN ./mvnw -B -DskipTests package

# ---------- Stage 2: small runtime image ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Never run the app as root inside the container
RUN useradd --system --create-home appuser
COPY --from=build /workspace/target/*.jar app.jar
# Unpack the jar once at build time, so Java does less work at every start
RUN java -Djarmode=tools -jar app.jar extract --destination extracted && rm app.jar
USER appuser

EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar extracted/app.jar"]