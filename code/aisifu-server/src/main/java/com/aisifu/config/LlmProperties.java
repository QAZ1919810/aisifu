package com.aisifu.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app.llm")
public class LlmProperties {
    private String provider = "deepseek";
    private String baseUrl = "https://api.deepseek.com";
    private String model = "deepseek-chat";
    private String apiKeyFile;
    private String apiKey = "";
    private int connectTimeoutSeconds = 10;
    private int readTimeoutSeconds = 90;
    private double temperature = 0.3;
}
