FROM docker:27-cli AS docker

FROM jenkins/jenkins:lts-jdk21
USER root

# docker command line, so pipeline steps can talk to the host's Docker
COPY --from=docker /usr/local/bin/docker /usr/local/bin/docker

RUN jenkins-plugin-cli --plugins workflow-aggregator git junit

# only needed when Docker is newer than Testcontainers 1.20 (see README)
RUN echo "api.version=1.44" > /root/.docker-java.properties
