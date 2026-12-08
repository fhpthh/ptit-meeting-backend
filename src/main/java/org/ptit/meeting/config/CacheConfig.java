package org.ptit.meeting.config;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.common.constant.CacheNames;
import org.ptit.meeting.modules.auth.dto.response.AuthResponse;
import org.ptit.meeting.modules.notification.dto.response.UnreadCountResponse;
import org.ptit.meeting.modules.timetable.dto.response.StudentSemesterResponse;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

@Slf4j
@Configuration
@EnableCaching
public class CacheConfig {

  @Bean
  public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory,
      ObjectMapper objectMapper) {
    var types = objectMapper.getTypeFactory();
    RedisCacheWriter writer = RedisCacheWriter.nonLockingRedisCacheWriter(
        connectionFactory, BatchStrategies.scan(1000));
    RedisCacheManager manager = new RedisCacheManager(writer,
        RedisCacheConfiguration.defaultCacheConfig(), false, Map.of(
            CacheNames.USER_PROFILES,
            configuration(objectMapper, types.constructType(AuthResponse.UserSummary.class)),
            CacheNames.UNREAD_COUNTS,
            configuration(objectMapper, types.constructType(UnreadCountResponse.class)),
            CacheNames.STUDENT_SEMESTERS,
            configuration(objectMapper,
                types.constructCollectionType(List.class, StudentSemesterResponse.class)))) {
      @Override
      protected RedisCache createRedisCache(String name, RedisCacheConfiguration configuration) {
        return new ReadThroughRedisCache(name, writer, configuration);
      }
    };
    manager.setTransactionAware(true);
    return manager;
  }

  private RedisCacheConfiguration configuration(ObjectMapper mapper, JavaType type) {
    return RedisCacheConfiguration.defaultCacheConfig()
        .computePrefixWith(name -> "ptit:cache:v1:" + name + ":")
        .entryTtl(Duration.ofSeconds(30))
        .disableCachingNullValues()
        .serializeValuesWith(SerializationPair.fromSerializer(
            new Jackson2JsonRedisSerializer<>(mapper, type)));
  }

  // Handle failures inside the cache, including writes deferred until AFTER_COMMIT.
  private static final class ReadThroughRedisCache extends RedisCache {

    private ReadThroughRedisCache(String name, RedisCacheWriter writer,
        RedisCacheConfiguration configuration) {
      super(name, writer, configuration);
    }

    @Override
    protected Object lookup(Object key) {
      try {
        return super.lookup(key);
      } catch (RuntimeException exception) {
        log.warn("Cache read failed; loading from database: cache={}", getName());
        return null;
      }
    }

    @Override
    public void put(Object key, Object value) {
      write(() -> super.put(key, value));
    }

    @Override
    public void evict(Object key) {
      write(() -> super.evict(key));
    }

    @Override
    public boolean evictIfPresent(Object key) {
      try {
        return super.evictIfPresent(key);
      } catch (RuntimeException exception) {
        log.warn("Cache eviction failed; entry will expire: cache={}", getName());
        return false;
      }
    }

    @Override
    public void clear() {
      write(super::clear);
    }

    private void write(Runnable action) {
      try {
        action.run();
      } catch (RuntimeException exception) {
        log.warn("Cache update failed; entries will expire: cache={}", getName());
      }
    }
  }
}
