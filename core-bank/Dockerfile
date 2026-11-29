# core-bank: compila com Maven e JDK, roda só com o JRE, como usuário comum.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml ./
# Dependências numa camada própria: mudar o código não baixa tudo de novo.
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B -DskipTests package && cp target/core-bank-*.jar /app.jar

FROM eclipse-temurin:25-jre
RUN groupadd --system --gid 10001 lastro && useradd --system --uid 10001 --gid lastro lastro
COPY --from=build /app.jar /app/app.jar
# Ajustável por quem roda a imagem: em máquina de 512 MB vale apertar a memória.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
USER lastro
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
