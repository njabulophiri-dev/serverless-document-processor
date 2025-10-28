const cdk = require('aws-cdk-lib');
const s3 = require('aws-cdk-lib/aws-s3');
const lambda = require('aws-cdk-lib/aws-lambda');
const dynamodb = require('aws-cdk-lib/aws-dynamodb');
const eventsources = require('aws-cdk-lib/aws-lambda-event-sources');

class NjabuloDocumentProcessorStack extends cdk.Stack {
  constructor(scope, id, props) {
    super(scope, id, props);

    // S3 Buckets
    const uploadBucket = new s3.Bucket(this, 'UploadBucket', {
      removalPolicy: cdk.RemovalPolicy.DESTROY,
      autoDeleteObjects: true
    });

    const processedBucket = new s3.Bucket(this, 'ProcessedBucket', {
      removalPolicy: cdk.RemovalPolicy.DESTROY,
      autoDeleteObjects: true
    });

    // DynamoDB Table
    const metadataTable = new dynamodb.Table(this, 'DocumentMetadata', {
      partitionKey: { name: 'documentId', type: dynamodb.AttributeType.STRING },
      removalPolicy: cdk.RemovalPolicy.DESTROY
    });

    // Lambda Function
    const processorLambda = new lambda.Function(this, 'SpringDocumentProcessor', {
      runtime: lambda.Runtime.JAVA_17,
      handler: 'org.springframework.cloud.function.adapter.aws.FunctionInvoker::handleRequest',
      code: lambda.Code.fromAsset('../target/document-processor-0.0.1-SNAPSHOT.jar'),
      timeout: cdk.Duration.seconds(30),
      memorySize: 512,
      environment: {
        PROCESSED_BUCKET: processedBucket.bucketName,
        METADATA_TABLE: metadataTable.tableName,
        SPRING_PROFILES_ACTIVE: 'aws',
        DEVELOPER: 'Njabulo Phiri'
      }
    });

    // Grant permissions
    uploadBucket.grantRead(processorLambda);
    processedBucket.grantReadWrite(processorLambda);
    metadataTable.grantReadWriteData(processorLambda);

    // Add S3 trigger
    processorLambda.addEventSource(new eventsources.S3EventSource(uploadBucket, {
      events: [s3.EventType.OBJECT_CREATED]
    }));

    // Outputs
    new cdk.CfnOutput(this, 'UploadBucketName', {
      value: uploadBucket.bucketName,
      description: 'Bucket for uploading documents'
    });

    new cdk.CfnOutput(this, 'ProcessedBucketName', {
      value: processedBucket.bucketName,
      description: 'Bucket for processed documents'
    });

    new cdk.CfnOutput(this, 'MetadataTableName', {
      value: metadataTable.tableName,
      description: 'DynamoDB table for metadata'
    });

    new cdk.CfnOutput(this, 'LambdaFunctionName', {
      value: processorLambda.functionName,
      description: 'Spring Boot Lambda function'
    });

    console.log('🚀 Njabulo Document Processor Stack created!');
  }
}

const app = new cdk.App();
new NjabuloDocumentProcessorStack(app, 'NjabuloDocumentProcessorStack');
app.synth();