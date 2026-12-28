FROM jenkins/jenkins:lts-jdk21

ENV JAVA_OPTS="-Djenkins.install.runSetupWizard=false"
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

COPY plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt

COPY casc.yaml /var/jenkins_conf/casc.yaml
