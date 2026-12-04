# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Só o pom.xml primeiro: enquanto ele não mudar, o Docker reaproveita esta camada
# e as dependências não são resolvidas de novo.
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp dependency:go-offline

# Os testes rodam no CI: aqui dentro não há Docker para o Testcontainers.
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp package -DskipTests

RUN cp target/*.jar application.jar \
 && java -Djarmode=tools -jar application.jar extract --layers --destination extraido

# Traz curl, usado pelo healthcheck do compose.
FROM eclipse-temurin:21-jre-noble
WORKDIR /app

# Usuário de sistema, sem senha e sem pasta pessoal. Quem explorar uma falha na aplicação
# não vira root dentro do container.
RUN groupadd --system workflow \
 && useradd --system --gid workflow --no-create-home workflow

# Uma camada por grupo, da que menos muda para a que mais muda. Mudar uma linha de código
# só troca a última camada (alguns KB); o resto vem do cache no build, no push e no pull.
COPY --from=build /build/extraido/dependencies/ ./
COPY --from=build /build/extraido/spring-boot-loader/ ./
COPY --from=build /build/extraido/snapshot-dependencies/ ./
COPY --from=build /build/extraido/application/ ./

USER workflow
EXPOSE 8080

# Sem ajuste, a JVM usa só 25% da memória do container para o heap. 75% é um bom padrão para
# um container que só roda esta aplicação; o compose sobrescreve por serviço.
# ExitOnOutOfMemoryError: sem memória, o processo morre (e o "restart" do compose o sobe de novo).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "-jar", "application.jar"]
