package com.njabulophiri_dev.documentprocessor.aws;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.S3Event;
import com.amazonaws.services.lambda.runtime.events.models.s3.S3EventNotification;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
@Component
public class LambdaHandler implements RequestHandler<S3Event, String> {

    private static final Logger logger = LoggerFactory.getLogger(LambdaHandler.class);

    private final S3Client s3Client;
    private final DynamoDbClient dynamoDbClient;
    private final ObjectMapper objectMapper;

    private static final String PROCESSED_BUCKET = System.getenv("PROCESSED_BUCKET");
    private static final String METADATA_TABLE = System.getenv("METADATA_TABLE");

    public LambdaHandler() {
        this.s3Client = S3Client.builder().region(Region.US_EAST_1).build();
        this.dynamoDbClient = DynamoDbClient.builder().region(Region.US_EAST_1).build();
        this.objectMapper = new ObjectMapper();
    }

    @Override
    public String handleRequest(S3Event s3Event, Context context) {
        try {
            logger.info("🚀 Njabulo's Spring Boot Lambda triggered! Processing S3 event");

            for (S3EventNotification.S3EventNotificationRecord record : s3Event.getRecords()) {
                String bucketName = record.getS3().getBucket().getName();
                String key = URLDecoder.decode(record.getS3().getObject().getKey(), StandardCharsets.UTF_8.toString());

                logger.info("📁 Processing file: {} from bucket: {}", key, bucketName);

                // Get file metadata from S3
                var fileInfo = s3Client.headObject(b -> b.bucket(bucketName).key(key));
                String contentType = fileInfo.contentType();
                long fileSize = fileInfo.contentLength();

                logger.info("📄 File info - Type: {}, Size: {} bytes", contentType, fileSize);

                // Create processed metadata file
                String processedKey = "processed/" + key + "-metadata.json";
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("originalFile", key);
                metadata.put("size", fileSize);
                metadata.put("type", contentType);
                metadata.put("processedBy", "Njabulo's Spring Boot Lambda");
                metadata.put("developer", "Njabulo Phiri");
                metadata.put("timestamp", java.time.Instant.now().toString());

                String processedContent = objectMapper.writeValueAsString(metadata);

                // Upload to processed bucket
                PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                        .bucket(PROCESSED_BUCKET)
                        .key(processedKey)
                        .contentType("application/json")
                        .build();

                s3Client.putObject(putObjectRequest, RequestBody.fromString(processedContent));

                // Store metadata in DynamoDB
                Map<String, AttributeValue> item = new HashMap<>();
                item.put("documentId", AttributeValue.builder().s(key).build());
                item.put("originalBucket", AttributeValue.builder().s(bucketName).build());
                item.put("fileSize", AttributeValue.builder().n(String.valueOf(fileSize)).build());
                item.put("contentType", AttributeValue.builder().s(contentType).build());
                item.put("processedAt", AttributeValue.builder().s(java.time.Instant.now().toString()).build());
                item.put("processedKey", AttributeValue.builder().s(processedKey).build());
                item.put("developer", AttributeValue.builder().s("Njabulo Phiri").build());
                item.put("springBootVersion", AttributeValue.builder().s("3.1.5").build());

                PutItemRequest putItemRequest = PutItemRequest.builder()
                        .tableName(METADATA_TABLE)
                        .item(item)
                        .build();

                dynamoDbClient.putItem(putItemRequest);

                logger.info("✅ Successfully processed: {}", key);
                logger.info("📊 Created: {} in processed bucket", processedKey);
                logger.info("💾 Stored metadata in DynamoDB");
            }

            return "🎉 Njabulo's Spring Boot Processing completed for " + s3Event.getRecords().size() + " files";

        } catch (Exception e) {
            logger.error("❌ Error processing S3 event", e);
            throw new RuntimeException("Processing failed", e);
        }
    }
}