FROM maven:3.9.6-eclipse-temurin-17 AS builder
WORKDIR /build
COPY pom.xml .
COPY supply-chain-backend/pom.xml supply-chain-backend/pom.xml
RUN mvn -B -f supply-chain-backend/pom.xml dependency:go-offline
COPY supply-chain-backend/src supply-chain-backend/src
RUN mvn -B -f supply-chain-backend/pom.xml package -DskipTests

FROM eclipse-temurin:17-jre
ENV TZ=Asia/Shanghai
RUN ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone
WORKDIR /app
COPY --from=builder /build/supply-chain-backend/target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["sh", "-c", "java -Duser.timezone=Asia/Shanghai -jar app.jar --spring.profiles.active=${SPRING_PROFILES_ACTIVE:-prod}"]
