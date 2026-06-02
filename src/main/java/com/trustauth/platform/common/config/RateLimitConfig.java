package com.trustauth.platform.common.config;

import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import lombok.Data;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "trustauth.rate-limit")
@Data
public class RateLimitConfig {

    private BucketConfig auth  = new BucketConfig(10, 10, 60);
    private BucketConfig api   = new BucketConfig(100, 100, 60);
    private BucketConfig admin = new BucketConfig(50, 50, 60);

    @Data
    public static class BucketConfig {
        private long capacity;
        private long refillTokens;
        private long refillPeriodSeconds;

        public BucketConfig(long capacity, long refillTokens, long refillPeriodSeconds) {
            this.capacity = capacity;
            this.refillTokens = refillTokens;
            this.refillPeriodSeconds = refillPeriodSeconds;
        }
    }

    @Bean
    public RedisClient redisClient(RedisProperties redisProperties) {
        RedisURI.Builder builder = RedisURI.builder()
                .withHost(redisProperties.getHost() != null ? redisProperties.getHost() : "localhost")
                .withPort(redisProperties.getPort() != 0 ? redisProperties.getPort() : 6379);

        if (redisProperties.getPassword() != null && !redisProperties.getPassword().isEmpty()) {
            builder.withPassword(redisProperties.getPassword().toCharArray());
        }

        if (redisProperties.getDatabase() != 0) {
            builder.withDatabase(redisProperties.getDatabase());
        }

        return RedisClient.create(builder.build());
    }

    @Bean
    public ProxyManager<byte[]> bucketProxyManager(RedisClient redisClient) {
        return LettuceBasedProxyManager.builderFor(redisClient)
                .build();
    }
}
