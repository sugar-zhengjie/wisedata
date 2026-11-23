package com.wisedata.harness.memory;

import com.wisedata.harness.persistence.HarnessAgentMemory;
import com.wisedata.harness.persistence.HarnessAgentMemoryMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MemoryService {

    public static final String PREF_LAST_AGENT = "pref.lastAgent";
    public static final String PREF_LAST_INTENT = "pref.lastIntent";

    private final HarnessAgentMemoryMapper memoryMapper;

    public void remember(String principalId, String key, String value, String sessionId) {
        HarnessAgentMemory existing = memoryMapper.selectOne(new LambdaQueryWrapper<HarnessAgentMemory>()
                .eq(HarnessAgentMemory::getPrincipalId, principalId)
                .eq(HarnessAgentMemory::getMemoryKey, key));
        if (existing == null) {
            HarnessAgentMemory m = new HarnessAgentMemory();
            m.setPrincipalId(principalId);
            m.setMemoryKey(key);
            m.setMemoryValue(value);
            m.setSourceSession(sessionId);
            m.setCreatedAt(LocalDateTime.now());
            m.setUpdatedAt(LocalDateTime.now());
            memoryMapper.insert(m);
        } else {
            existing.setMemoryValue(value);
            existing.setSourceSession(sessionId);
            existing.setUpdatedAt(LocalDateTime.now());
            memoryMapper.updateById(existing);
        }
    }

    public Map<String, String> loadAll(String principalId) {
        return memoryMapper.selectList(new LambdaQueryWrapper<HarnessAgentMemory>()
                        .eq(HarnessAgentMemory::getPrincipalId, principalId))
                .stream()
                .collect(Collectors.toMap(HarnessAgentMemory::getMemoryKey, HarnessAgentMemory::getMemoryValue, (a, b) -> b));
    }

    public List<HarnessAgentMemory> list(String principalId) {
        return memoryMapper.selectList(new LambdaQueryWrapper<HarnessAgentMemory>()
                .eq(HarnessAgentMemory::getPrincipalId, principalId)
                .orderByDesc(HarnessAgentMemory::getUpdatedAt));
    }
}