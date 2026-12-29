pipeline {
  agent any
  options {
    disableConcurrentBuilds()
  }
  parameters {
    string(name: 'APPROVAL_TIMEOUT_MINUTES', defaultValue: '2')
  }
  environment {
    SERVICE_DIR = 'services/lms-authnusers'
    SERVICE_NAME = 'lms-authnusers'
    PROMOTION = 'approval'
    GIT_COMMIT = '51364979dd811f5b271c0ebece13f56941b66b2e'
  }
  stages {
        stage('Deliver to dev and staging') {
          when {
            expression { true }
          }
          options {
            lock('stand-in-host')
          }
          stages {
            stage('Deploy dev') {
              steps {
                deployTo('dev')
              }
            }
            stage('Smoke dev') {
              steps {
                smokeTest('dev', '')
              }
            }
            stage('Deploy staging') {
              steps {
                deployTo('staging')
              }
            }
            stage('Smoke staging') {
              steps {
                smokeTest('staging', '')
              }
            }
          }
        }
        stage('Notify') {
          when {
            allOf {
              expression { true }
              environment name: 'PROMOTION', value: 'approval'
            }
          }
          steps {
            script {
              def stagingPort = sh(returnStdout: true, script: '. infra/stack/env/staging.env && echo "$USERS_PORT"').trim()
              emailext to: '',
                recipientProviders: [requestor(), developers()],
                subject: "Approval needed: ${env.SERVICE_NAME} ${env.GIT_COMMIT} to prod",
                body: """${env.SERVICE_NAME} commit ${env.GIT_COMMIT} passed the staging smoke test.

Image: ${readFile("${env.SERVICE_DIR}/target/image/published.txt").trim()}
Staging: http://${env.ENVIRONMENT_PUBLIC_HOST}:${stagingPort}/actuator/health
Approve or reject (members of ${env.RELEASE_APPROVERS} only): ${env.BUILD_URL}input/
Build: ${env.BUILD_URL}
The request expires after ${params.APPROVAL_TIMEOUT_MINUTES} minutes; prod is then left unchanged."""
            }
          }
        }
        stage('Approval') {
          when {
            allOf {
              expression { true }
              environment name: 'PROMOTION', value: 'approval'
            }
          }
          steps {
            timeout(time: params.APPROVAL_TIMEOUT_MINUTES as Integer, unit: 'MINUTES') {
              script {
                def approver = input message: "Deploy ${env.SERVICE_NAME} ${env.GIT_COMMIT} to prod?",
                  ok: 'Approve',
                  submitter: env.RELEASE_APPROVERS,
                  submitterParameter: 'APPROVER'
                echo "Prod deploy of ${env.GIT_COMMIT} approved by ${approver}"
              }
            }
          }
        }
        stage('Deliver to prod') {
          when {
            expression { true }
          }
          options {
            lock('stand-in-host')
          }
          stages {
            stage('Deploy prod') {
              steps {
                deployTo('prod')
              }
            }
            stage('Smoke prod') {
              steps {
                smokeTest('prod', '--read-only')
                dir(env.SERVICE_DIR) {
                  remoteDocker {
                    sh 'sh "$WORKSPACE/infra/ci/digest-check.sh" prod "$SERVICE_NAME" target/image/published.txt'
                  }
                  script {
                    currentBuild.description = "commit ${env.GIT_COMMIT} prod ${readFile('target/image/published.txt').trim()}"
                  }
                }
              }
            }
          }
        }
  }
}

def deployTo(String environmentName) {
  dir(env.SERVICE_DIR) {
    remoteDocker {
      sh "DEPLOY_SERVICE=\"\$SERVICE_NAME\" sh \"\$WORKSPACE/infra/ci/deploy.sh\" ${environmentName} \"\$GIT_COMMIT\" target/deploy/${environmentName}"
    }
  }
}

def smokeTest(String environmentName, String mode) {
  withEnv(["DEPLOY_HOST=${env.REMOTE_HOST}"]) {
    sh "sh \"\$WORKSPACE/infra/ci/smoke.sh\" ${environmentName} \"\$SERVICE_NAME\" ${mode}"
  }
}

def remoteDocker(Closure body) {
  withCredentials([
    sshUserPrivateKey(credentialsId: 'remote-ssh', keyFileVariable: 'REMOTE_KEY'),
    file(credentialsId: 'remote-known-hosts', variable: 'REMOTE_KNOWN_HOSTS'),
    usernamePassword(credentialsId: 'ghcr-pull', usernameVariable: 'GHCR_USER', passwordVariable: 'GHCR_TOKEN')
  ]) {
    sh 'sh "$WORKSPACE/infra/remote/ssh-setup.sh" "$REMOTE_HOST" "$REMOTE_HOST" 22 "$REMOTE_USER" "$REMOTE_KEY" "$REMOTE_KNOWN_HOSTS"'
    withEnv([
      "DOCKER_HOST=ssh://${env.REMOTE_USER}@${env.REMOTE_HOST}",
      "DEPLOY_HOST=${env.REMOTE_HOST}",
      "DOCKER_CONFIG=${env.WORKSPACE}/.docker-ghcr-deploy"
    ]) {
      try {
        sh 'printf \'%s\' "$GHCR_TOKEN" | docker --host unix:///var/run/docker.sock login ghcr.io -u "$GHCR_USER" --password-stdin'
        body()
      } finally {
        sh 'rm -rf "$DOCKER_CONFIG"'
      }
    }
  }
}
