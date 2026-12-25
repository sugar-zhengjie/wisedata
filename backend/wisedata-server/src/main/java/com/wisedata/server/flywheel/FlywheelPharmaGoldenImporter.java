package com.wisedata.server.flywheel;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wisedata.harness.persistence.HarnessEvalGolden;
import com.wisedata.harness.persistence.HarnessEvalGoldenMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class FlywheelPharmaGoldenImporter {

    private static final Pattern NUMBERED = Pattern.compile("^\\s*(\\d+)\\.\\s+(.+)$");

    private final HarnessEvalGoldenMapper goldenMapper;

    public Map<String, Object> importPharmaQuestions(long projectId, String filePathOrNull) {
        List<String> lines = readLines(filePathOrNull);
        int imported = 0;
        int skipped = 0;
        for (String line : lines) {
            Matcher m = NUMBERED.matcher(line);
            if (!m.matches()) {
                continue;
            }
            String num = m.group(1);
            String prompt = m.group(2).trim();
            if (prompt.length() < 8) {
                skipped++;
                continue;
            }
            String caseCode = "pharma_q_" + num;
            HarnessEvalGolden existing = goldenMapper.selectOne(new LambdaQueryWrapper<HarnessEvalGolden>()
                    .eq(HarnessEvalGolden::getProjectId, projectId)
                    .eq(HarnessEvalGolden::getCaseCode, caseCode)
                    .last("LIMIT 1"));
            if (existing != null) {
                skipped++;
                continue;
            }
            HarnessEvalGolden row = new HarnessEvalGolden();
            row.setProjectId(projectId);
            row.setCaseCode(caseCode);
            row.setAgentType("ANALYTICS");
            row.setUserPrompt(prompt);
            row.setEvalMode("DSL");
            row.setExpectedDslJson("{}");
            row.setExpectedReply("");
            row.setMinSimilarity(0.75);
            row.setEnabled(true);
            row.setCreatedAt(LocalDateTime.now());
            goldenMapper.insert(row);
            imported++;
        }
        log.info("pharma golden import project={} imported={} skipped={}", projectId, imported, skipped);
        return Map.of("imported", imported, "skipped", skipped);
    }

    private List<String> readLines(String filePathOrNull) {
        List<String> out = new ArrayList<>();
        try {
            if (StringUtils.hasText(filePathOrNull) && Files.isRegularFile(Path.of(filePathOrNull))) {
                return Files.readAllLines(Path.of(filePathOrNull), StandardCharsets.UTF_8);
            }
            var resource = new ClassPathResource("fixtures/pharma-demo-ods-QUESTIONS.md");
            if (!resource.exists()) {
                Path deploy = Path.of("deploy/fixtures/pharma-demo-ods/QUESTIONS.md");
                if (Files.isRegularFile(deploy)) {
                    return Files.readAllLines(deploy, StandardCharsets.UTF_8);
                }
            } else {
                try (var reader = new BufferedReader(new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        out.add(line);
                    }
                }
                return out;
            }
            Path deploy = Path.of("deploy/fixtures/pharma-demo-ods/QUESTIONS.md");
            if (Files.isRegularFile(deploy)) {
                return Files.readAllLines(deploy, StandardCharsets.UTF_8);
            }
        } catch (Exception ex) {
            log.warn("pharma questions read failed: {}", ex.getMessage());
        }
        return out;
    }
}