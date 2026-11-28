package cl.duoc.tickets;

import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Component
class TicketStorage {
    private final String bucket;
    private final S3Client s3;

    TicketStorage(@Value("${TICKETS_BUCKET}") String bucket,
                  @Value("${AWS_REGION:us-east-1}") String region) {
        this.bucket = bucket;
        this.s3 = S3Client.builder().region(Region.of(region))
                .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(8))
                        .apiCallAttemptTimeout(Duration.ofSeconds(3)))
                .build();
    }

    void put(UUID id, byte[] content) {
        call(() -> s3.putObject(r -> r.bucket(bucket).key(key(id)).contentType("application/json"),
                RequestBody.fromBytes(content)));
    }

    byte[] get(UUID id) {
        return call(() -> s3.getObjectAsBytes(r -> r.bucket(bucket).key(key(id)))).asByteArray();
    }

    void delete(UUID id) {
        call(() -> s3.deleteObject(r -> r.bucket(bucket).key(key(id))));
    }

    private String key(UUID id) {
        return "tickets/" + id + ".json";
    }

    private <T> T call(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (SdkException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Error de almacenamiento S3", e);
        }
    }

    @PreDestroy
    void close() {
        s3.close();
    }
}

