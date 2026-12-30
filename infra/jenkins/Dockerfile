FROM jenkins/jenkins:lts-jdk21

ENV JAVA_OPTS="-Djenkins.install.runSetupWizard=false -Dhudson.tasks.MailSender.SEND_TO_UNKNOWN_USERS=true"
ENV CASC_JENKINS_CONFIG=/var/jenkins_conf/casc.yaml

USER root
COPY extra-ca-certs/ /usr/local/share/ca-certificates/extra/
RUN update-ca-certificates \
    && for cert in /usr/local/share/ca-certificates/extra/*.crt; do \
         if [ -f "$cert" ]; then \
           keytool -importcert -noprompt -cacerts -storepass changeit -alias "$(basename "$cert" .crt)" -file "$cert"; \
         fi; \
       done
USER jenkins

COPY --from=docker:27-cli@sha256:851f91d241214e7c6db86513b270d58776379aacc5eb9c4a87e5b47115e3065c /usr/local/bin/docker /usr/local/bin/docker
COPY --from=docker:27-cli@sha256:851f91d241214e7c6db86513b270d58776379aacc5eb9c4a87e5b47115e3065c /usr/local/libexec/docker/cli-plugins/docker-buildx /usr/local/libexec/docker/cli-plugins/docker-buildx
COPY --from=aquasec/trivy:0.77.0@sha256:6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36 /usr/local/bin/trivy /usr/local/bin/trivy

COPY plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt

COPY casc.yaml /var/jenkins_conf/casc.yaml
