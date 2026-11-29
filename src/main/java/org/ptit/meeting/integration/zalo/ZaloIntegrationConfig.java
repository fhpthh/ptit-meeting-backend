package org.ptit.meeting.integration.zalo;

import java.time.Duration;
import org.ptit.meeting.config.ZaloProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Khởi tạo Bean RestClient riêng cho Zalo Bot API với timeout độc lập và tái sử dụng kết nối.
 */
@Configuration
@ConditionalOnProperty(prefix = "application.zalo", name = "enabled", havingValue = "true")
public class ZaloIntegrationConfig {

  @Bean("zaloRestClient")
  public RestClient zaloRestClient(ZaloProperties properties) {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()));
    factory.setReadTimeout(Duration.ofMillis(properties.getReadTimeoutMs()));

    return RestClient.builder()
        .baseUrl(properties.getApiBaseUrl())
        .requestFactory(factory)
        .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .build();
  }
}
