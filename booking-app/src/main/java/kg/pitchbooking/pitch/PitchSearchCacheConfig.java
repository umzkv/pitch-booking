package kg.pitchbooking.pitch;

import java.time.Duration;
import kg.pitchbooking.common.web.PageResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * The cache advice wraps the transactional one. A hit therefore takes no database connection,
 * and eviction happens after the commit. A search that read the old data before the commit may still
 * cache it after the eviction; the time to live limits how long such a page is served.
 */
@Configuration
@EnableCaching(order = Ordered.HIGHEST_PRECEDENCE)
public class PitchSearchCacheConfig implements CachingConfigurer {

    static final String PITCH_SEARCH = "pitch-search";

    @Bean
    public RedisCacheManagerBuilderCustomizer pitchSearchCacheCustomizer(
            RedisConnectionFactory connectionFactory,
            JsonMapper jsonMapper,
            @Value("${app.cache.pitch-search-ttl}") Duration timeToLive) {
        JavaType pageType = jsonMapper.getTypeFactory()
                .constructParametricType(PageResponse.class, PitchResponse.class);
        var configuration = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(timeToLive)
                .serializeValuesWith(SerializationPair.fromSerializer(
                        new JacksonJsonRedisSerializer<>(jsonMapper, pageType)));
        // Immediate writes: a change must be visible to the next search, not some time later.
        // SCAN instead of the default KEYS, which blocks Redis while it walks the whole key space.
        var writer = RedisCacheWriter.create(connectionFactory,
                writerConfig -> writerConfig.immediateWrites().batchStrategy(BatchStrategies.scan(100)));
        return builder -> builder.cacheWriter(writer).withCacheConfiguration(PITCH_SEARCH, configuration);
    }

    /** Redis is optional: when it is down, searches go to PostgreSQL. */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }
}
