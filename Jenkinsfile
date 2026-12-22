
pipeline {
    agent any

    tools {
        maven 'Maven-3.10.2'
    }

    environment {
        DOCKER_IMAGE = 'saintmathias/abidjan-tire-shop'
        CONTAINER_NAME = 'abidjan-tire-shop-jenkins'
        HOST_PORT = '8084'
        DATA_DIR = '/home/ec2-user/docker-data/abidjan-tire-shop-jenkins'
    }

    stages {

        stage('Checkout') {
            steps {
                echo 'Checking out Abidjan Tire Shop from GitHub'
                checkout scm
            }
        }

        stage('Build') {
            steps {
                echo 'Compiling Spring Boot application'
                sh 'mvn clean compile'
            }
        }

        stage('Test') {
            steps {
                echo 'Running automated tests'
                sh 'mvn test'
            }
            post {
                always {
                    junit allowEmptyResults: true,
                          testResults: 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('Package') {
            steps {
                echo 'Packaging Spring Boot WAR'
                sh 'mvn package -DskipTests'
                archiveArtifacts artifacts: 'target/*.war',
                                 fingerprint: true
            }
        }

        stage('Docker Build') {
            steps {
                echo 'Building Abidjan Tire Shop Docker image'
                sh '''
                    docker build \
                      -t ${DOCKER_IMAGE}:${BUILD_NUMBER} \
                      -t ${DOCKER_IMAGE}:latest .
                '''
            }
        }

        stage('Docker Hub Push') {
            steps {
                echo 'Publishing Docker images to Docker Hub'

                withCredentials([
                    usernamePassword(
                        credentialsId: 'dockerhub-credentials',
                        usernameVariable: 'DOCKER_USER',
                        passwordVariable: 'DOCKER_TOKEN'
                    )
                ]) {
                    sh '''
                        echo "$DOCKER_TOKEN" | docker login \
                          -u "$DOCKER_USER" --password-stdin

                        docker push ${DOCKER_IMAGE}:${BUILD_NUMBER}
                        docker push ${DOCKER_IMAGE}:latest

                        docker logout
                    '''
                }
            }
        }




        stage('Deploy to EC2') {
            steps {
                echo 'Deploying with container-preserving automatic rollback'

                sh '''
                    set -eu

                    PREVIOUS_CONTAINER="${CONTAINER_NAME}-previous"

                    # 1. Confirm the current container exists
                    if ! docker inspect "$CONTAINER_NAME" >/dev/null 2>&1; then
                        echo "ERROR: Current application container does not exist."
                        exit 1
                    fi

                    PREVIOUS_IMAGE=$(docker inspect \
                        --format='{{.Config.Image}}' \
                        "$CONTAINER_NAME")

                    echo "Previous image: $PREVIOUS_IMAGE"
                    echo "New image: ${DOCKER_IMAGE}:${BUILD_NUMBER}"

                    # 2. Prevent overwriting an existing backup
                    if docker inspect "$PREVIOUS_CONTAINER" >/dev/null 2>&1; then
                        echo "ERROR: Previous container already exists."
                        echo "Resolve it before starting another deployment."
                        exit 1
                    fi

                    # 3. Stop the existing container
                    if ! docker stop "$CONTAINER_NAME"; then
                        echo "ERROR: Could not stop original container."
                        exit 1
                    fi

                    # 4. Preserve the existing container
                    if ! docker rename "$CONTAINER_NAME" "$PREVIOUS_CONTAINER"; then
                        echo "ERROR: Could not rename original container."
                        docker start "$CONTAINER_NAME" || true
                        exit 1
                    fi

                    echo "Previous container safely preserved."

                    # 5. Start the new version
                    if docker run -d \
                        --name "$CONTAINER_NAME" \
                        -p "${HOST_PORT}:8081" \
                        -v "${DATA_DIR}:/app/data:Z" \
                        --restart unless-stopped \
                        "${DOCKER_IMAGE}:${BUILD_NUMBER}"; then

                        echo "New container started."

                        # 6. Wait for Docker health status
                        HEALTH_STATUS="starting"

                        for attempt in $(seq 1 36); do
                            HEALTH_STATUS=$(docker inspect \
                                --format='{{if .State.Health}}{{.State.Health.Status}}{{else}}missing{{end}}' \
                                "$CONTAINER_NAME" 2>/dev/null || echo "missing")

                            echo "Docker health status: $HEALTH_STATUS (attempt $attempt/36)"

                            case "$HEALTH_STATUS" in
                                healthy)
                                    echo "New deployment successful: Docker reports healthy."

                                    # 7. Remove previous container after success
                                    if docker rm "$PREVIOUS_CONTAINER"; then
                                        echo "Previous container removed."
                                    else
                                        echo "WARNING: Previous container cleanup failed."
                                    fi

                                    exit 0
                                    ;;
                                unhealthy)
                                    echo "ERROR: New application is unhealthy."
                                    break
                                    ;;
                                missing)
                                    echo "ERROR: New container has no Docker health check."
                                    break
                                    ;;
                                starting)
                                    sleep 5
                                    ;;
                                *)
                                    echo "ERROR: Unexpected Docker health status: $HEALTH_STATUS"
                                    break
                                    ;;
                            esac
                        done

                        echo "ERROR: New application did not become healthy within the allowed time."

                    else
                        echo "ERROR: New container failed to start."
                    fi

                    # 8. Automatic rollback
                    echo "Starting automatic rollback..."

                    docker rm -f "$CONTAINER_NAME" >/dev/null 2>&1 || true

                    # 9. Restore the original container name
                    if ! docker rename "$PREVIOUS_CONTAINER" "$CONTAINER_NAME"; then
                        echo "CRITICAL: Could not restore original container name."
                        exit 1
                    fi

                    # 10. Restart original application
                    if ! docker start "$CONTAINER_NAME"; then
                        echo "CRITICAL: Original container could not restart."
                        docker logs --tail 50 "$CONTAINER_NAME"
                        exit 1
                    fi

                    echo "Previous container restarted."

                    # 11. Verify rollback health
                    for attempt in $(seq 1 12); do
                        if curl -fsS \
                            "http://localhost:${HOST_PORT}/" \
                            -o /dev/null; then

                            echo "Rollback successful: $PREVIOUS_IMAGE"
                            exit 1
                        fi

                        echo "Rollback health check attempt $attempt failed."
                        sleep 5
                    done

                    # 12. Report unsuccessful rollback
                    echo "CRITICAL: Rollback application is unhealthy."
                    docker logs --tail 50 "$CONTAINER_NAME"
                    exit 1
                '''
            }
        }
    }

    post {
        success {
            emailext(
                to: 'itdevopstx7@gmail.com',
                subject: "SUCCESS: ${env.JOB_NAME} - Build #${env.BUILD_NUMBER}",
                mimeType: 'text/html',
                body: """
                    <h2>Abidjan Tire Shop Deployment Successful</h2>
                    <p><b>Job:</b> ${env.JOB_NAME}</p>
                    <p><b>Build:</b> #${env.BUILD_NUMBER}</p>
                    <p><b>Status:</b> SUCCESS</p>
                    <p>The application deployment completed successfully.</p>
                    <p><a href="${env.BUILD_URL}">View Jenkins Build</a></p>
                """
            )
        }

        failure {
            emailext(
                to: 'itdevopstx7@gmail.com',
                subject: "FAILURE: ${env.JOB_NAME} - Build #${env.BUILD_NUMBER}",
                mimeType: 'text/html',
                body: """
                    <h2>Abidjan Tire Shop Pipeline Failed</h2>
                    <p><b>Job:</b> ${env.JOB_NAME}</p>
                    <p><b>Build:</b> #${env.BUILD_NUMBER}</p>
                    <p><b>Status:</b> FAILURE</p>
                    <p>Please review the Jenkins console output.</p>
                    <p><a href="${env.BUILD_URL}console">View Console Output</a></p>
                """
            )
        }

        unstable {
            emailext(
                to: 'itdevopstx7@gmail.com',
                subject: "UNSTABLE: ${env.JOB_NAME} - Build #${env.BUILD_NUMBER}",
                body: "The Jenkins build is unstable. Review: ${env.BUILD_URL}console"
            )
        }

        aborted {
            emailext(
                to: 'itdevopstx7@gmail.com',
                subject: "ABORTED: ${env.JOB_NAME} - Build #${env.BUILD_NUMBER}",
                body: "The Jenkins build was aborted. Review: ${env.BUILD_URL}console"
            )
        }
    }

}
