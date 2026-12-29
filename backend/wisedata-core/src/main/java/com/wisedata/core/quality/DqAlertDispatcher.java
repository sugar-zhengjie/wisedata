package com.wisedata.core.quality;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wisedata.core.entity.DqRuleRun;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class DqAlertDispatcher {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public DqAlertDispatcher(RestClient outboundRestClient, ObjectMapper objectMapper) {
        this.restClient = outboundRestClient;
        this.objectMapper = objectMapper;
    }

    public void dispatch(String channelsCsv, DqRuleRun run, String ruleName) {
        String body = "质量规则「" + ruleName + "」状态=" + run.getStatus()
                + " 指标=" + run.getMetricValue() + " 阈值=" + run.getThreshold();
        dispatch(channelsCsv, body);
    }

    public void dispatch(String channelsCsv, String body) {
        if (channelsCsv == null || channelsCsv.isBlank()) {
            return;
        }
        List<String> channels = Arrays.stream(channelsCsv.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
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
            Map<String, String> payload = new LinkedHashMap<>();
            payload.put("text", body);
            restClient
                    .post()
                    .uri(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(objectMapper.writeValueAsString(payload))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception e) {
            log.warn("webhook alert failed: {}", e.getMessage());
        }
    }
}