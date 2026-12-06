pipeline {
    agent any

    options {
        disableConcurrentBuilds()
        timestamps()
    }

    triggers {
        pollSCM('H/5 * * * *')
    }

    environment {
        JAVA_HOME = '/usr/lib/jvm/java-17-openjdk-amd64'
    }

    stages {
        stage('Checkout') {
            steps {
                git branch: 'main',
                    url: 'https://github.com/mikajaht/mwccdc.git'
            }
        }

        stage('Build and Test') {
            steps {
                withCredentials([string(
                    credentialsId: 'stadium-db-password',
                    variable: 'POSTGRES_PASSWORD'
                )]) {
                    sh '''
                        set -eu
                        export PATH="$JAVA_HOME/bin:$PATH"
                        test_db="rewarding-ci-$BUILD_NUMBER"

                        cleanup() {
                            docker rm -f "$test_db" >/dev/null 2>&1 || true
                        }
                        trap cleanup EXIT

                        docker run -d --name "$test_db" \
                            -e POSTGRES_PASSWORD \
                            -e POSTGRES_USER=rewarding \
                            -e POSTGRES_DB=stadium_rewarding \
                            -p 127.0.0.1::5432 postgres:15

                        ready=false
                        for attempt in $(seq 1 60); do
                                                        if docker exec "$test_db" psql \
                                -U rewarding -d stadium_rewarding \
                                -tAc "SELECT 1" >/dev/null 2>&1; then
                                ready=true
                                break
                            fi
                            sleep 2
                        done
                        [ "$ready" = true ]

                        docker exec -i "$test_db" psql \
                            -v ON_ERROR_STOP=1 \
                            -U rewarding -d stadium_rewarding \
                            < db/stadium_tables.sql

                        db_port=$(docker port "$test_db" 5432/tcp | cut -d: -f2)
                        export SPRING_DATASOURCE_URL="jdbc:postgresql://127.0.0.1:$db_port/stadium_rewarding"
                        export SPRING_DATASOURCE_USERNAME=rewarding
                        export SPRING_DATASOURCE_PASSWORD="$POSTGRES_PASSWORD"

                        sh ./mvnw clean verify
                    '''
                }
            }

            post {
                always {
                    junit allowEmptyResults: true,
                        testResults: 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('Build Docker Image') {
            steps {
                sh 'docker build -t rewarding-app:$GIT_COMMIT .'
            }
        }

        stage('Deploy') {
            steps {
                withCredentials([string(
                    credentialsId: 'stadium-db-password',
                    variable: 'DB_PASSWORD'
                )]) {
                    sh '''
                        set -eu
                        export APP_IMAGE="rewarding-app:$GIT_COMMIT"
                        docker compose -p rewarding up -d --no-build

                        ready=false
                        for attempt in $(seq 1 60); do
                            if curl -fsS http://localhost:8081/preferences \
                                -o /dev/null &&
                               curl -fsS http://localhost:8081/rewards \
                                -o /dev/null; then
                                ready=true
                                break
                            fi
                            sleep 2
                        done

                        if [ "$ready" != true ]; then
                            docker compose -p rewarding logs --tail=80 app
                            exit 1
                        fi

                        docker compose -p rewarding ps
                    '''
                }
            }
        }
    }
}
// Verify automatic deployment
