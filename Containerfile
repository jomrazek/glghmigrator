FROM quay.io/rh-newcastle/pnc-openjdk-21-ubi9-base

COPY ./target/migrator.jar /tmp/app/migrator.jar

WORKDIR /tmp/app

USER 1001
ENTRYPOINT ["tail", "-f", "/dev/null"]