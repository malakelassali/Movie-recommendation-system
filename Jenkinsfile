pipeline {
    agent any

    stages {
        stage('Build and test') {
            steps {
                sh './mvnw -B verify'
            }
        }
    }

    post {
        always {
            junit allowEmptyResults: true, testResults: '**/target/*-reports/*.xml'
        }
    }
}
