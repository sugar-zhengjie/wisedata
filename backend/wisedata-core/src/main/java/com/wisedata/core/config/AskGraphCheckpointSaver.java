package com.wisedata.core.config;

/**
 * Ask StateGraph 澄清续答 checkpoint 存储策略。
 */
public enum AskGraphCheckpointSaver {
    /** 无 interrupt、无 saver */
    OFF,
    /** interrupt + 会话槽 {@code askGraphCheckpoint}，不注册 Graph Saver */
    SLOT_ONLY,
    /** 进程内 MemorySaver */
    MEMORY,
    /** RedisSaver（需 Redisson） */
    REDIS;

    public static AskGraphCheckpointSaver fromYaml(String value) {
        if (value == null || value.isBlank()) {
            return MEMORY;
        }
        return switch (value.trim().toLowerCase().replace('-', '_')) {
            case "off", "false", "0" -> OFF;
            case "slot_only", "slot" -> SLOT_ONLY;
            case "memory", "true", "1" -> MEMORY;
            case "redis" -> REDIS;
            default -> {
                try {
                    yield AskGraphCheckpointSaver.valueOf(value.trim().toUpperCase());
                } catch (IllegalArgumentException ex) {
                    yield MEMORY;
                }
            }
        };
    }

    public boolean clarifyingInterruptEnabled() {
        return this != OFF;
    }

    public boolean registersGraphSaver() {
        return this == MEMORY || this == REDIS;
    }
}