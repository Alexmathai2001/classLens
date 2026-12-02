package com.humaniti.classlens;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@Component
public class WorkerClient {
    private final RestClient http;

    public WorkerClient(Settings s) {
        var f = new SimpleClientHttpRequestFactory();
        f.setReadTimeout(Duration.ofMinutes(30)); // long recordings take a while on CPU
        this.http = RestClient.builder().baseUrl(s.workerUrl()).requestFactory(f).build();
    }

    public JsonNode analyze(String videoPath, String url, String vttPath) {
        Map<String, String> body = new HashMap<>();
        if (videoPath != null) body.put("video_path", videoPath);
        if (url != null) body.put("url", url);
        if (vttPath != null) body.put("vtt_path", vttPath);
        try {
            return http.post().uri("/analyze").body(body).retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException e) {          // 4xx from the worker carries a user-readable reason
            String detail = e.getResponseBodyAsString();
            try { detail = new ObjectMapper().readTree(detail).path("detail").asText(detail); } catch (Exception ignored) {}
            throw new IllegalStateException(detail);
        }
    }
}
