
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
                echo 'Deploying new Docker image to EC2'

                sh '''

                    docker stop ${CONTAINER_NAME} || true
                    docker rm ${CONTAINER_NAME} || true

                    docker run -d \
                      --name ${CONTAINER_NAME} \
                      -p ${HOST_PORT}:8081 \
                      -v ${DATA_DIR}:/app/data:Z \
                      --restart unless-stopped \
                      ${DOCKER_IMAGE}:${BUILD_NUMBER}

                    echo "Waiting for application startup..."
                    sleep 15

                    for attempt in $(seq 1 12); do
                        if curl -fsS http://localhost:${HOST_PORT}/ \
                           -o /dev/null; then
                            echo "Deployment successful: HTTP 200"
                            exit 0
                        fi

                        echo "Waiting for application... attempt $attempt"
                        sleep 5
                    done

                    echo "Deployment health check failed"
                    docker logs --tail 50 ${CONTAINER_NAME}
                    exit 1
                '''
            }
        }
    }

    post {
        success {
            echo 'Abidjan Tire Shop CI/CD pipeline completed successfully!'
        }

        failure {
            echo 'Abidjan Tire Shop pipeline failed. Check the stage logs.'
        }
    }
}

