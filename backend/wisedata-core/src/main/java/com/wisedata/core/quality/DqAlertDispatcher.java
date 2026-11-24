package com.wisedata.core.quality;

import com.wisedata.core.entity.DqRuleRun;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

@Slf4j
@Service
public class DqAlertDispatcher {

    public void dispatch(String channelsCsv, DqRuleRun run, String ruleName) {
        if (channelsCsv == null || channelsCsv.isBlank()) {
            return;
        }
        List<String> channels = Arrays.stream(channelsCsv.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
        String body = "DQ rule " + ruleName + " status=" + run.getStatus()
                + " metric=" + run.getMetricValue() + " threshold=" + run.getThreshold();
        for (String ch : channels) {
            if (ch.startsWith("webhook:")) {
                postWebhook(ch.substring("webhook:".length()), body);
            } else if (ch.startsWith("wecom:") || ch.startsWith("email:")) {
                log.info("[DQ-ALERT] channel={} body={}", ch, body);
            } else {
                log.info("[DQ-ALERT] channel={} body={}", ch, body);
            }
        }
    }

    private void postWebhook(String url, String body) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"text\":\"" + escape(body) + "\"}", StandardCharsets.UTF_8))
                    .build();
            HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            log.warn("webhook alert failed: {}", e.getMessage());
        }
    }

    private String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}