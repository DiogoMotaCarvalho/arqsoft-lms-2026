FROM ubuntu:24.04

COPY jenkins/extra-ca-certs/ /usr/local/share/ca-certificates/extra/

RUN apt-get update -q \
    && apt-get install -y -q --no-install-recommends openssh-server sudo iproute2 ca-certificates \
    && update-ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /run/sshd \
    && useradd --create-home --shell /bin/bash admin \
    && passwd --lock admin \
    && echo 'admin ALL=(ALL) NOPASSWD:ALL' > /etc/sudoers.d/admin \
    && install -d -m 700 -o admin -g admin /home/admin/.ssh

COPY remote/entrypoint.sh /usr/local/bin/entrypoint.sh

EXPOSE 22
ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
