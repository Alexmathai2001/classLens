package com.humaniti.classlens;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("classlens")
public record Settings(String workerUrl, String dataDir, String appPassword, Thresholds thresholds) {
    public record Thresholds(double excellent, double good, double average) {}
}
