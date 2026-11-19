package pl.edu.pwr.io;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = "minio.enabled", havingValue = "true", matchIfMissing = true)
public class MinioConfig {

    @Value("${minio.url}")
    private String url;

    @Value("${minio.access-key}")
    private String accessKey;

    @Value("${minio.secret-key}")
    private String secretKey;

    @Value("${minio.bucket}")
    private String bucket;

    @Bean
    public MinioClient minioClient() {
        return MinioClient.builder()
                .endpoint(url)
                .credentials(accessKey, secretKey)
                .build();
    }

    @Bean
    @org.springframework.context.annotation.Profile("!test")
    public ApplicationRunner minioInit(MinioClient minioClient) {
        return args -> {
            try {
                boolean exists = minioClient.bucketExists(
                        BucketExistsArgs.builder().bucket(bucket).build()
                );
                if (!exists) {
                    minioClient.makeBucket(
                            MakeBucketArgs.builder().bucket(bucket).build()
                    );
                }
            } catch (Exception ex) {
                // Izolacja awarii zewnętrznego serwisu (WNF-48): brak magazynu obiektów
                // nie zatrzymuje aplikacji – nieaktywne jest tylko przesyłanie zdjęć.
                org.slf4j.LoggerFactory.getLogger(MinioConfig.class)
                        .warn("MinIO niedostępne przy starcie ({}): przesyłanie zdjęć nieaktywne", ex.getMessage());
            }
        };
    }
}
